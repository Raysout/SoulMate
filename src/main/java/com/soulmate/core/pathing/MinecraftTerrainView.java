package com.soulmate.core.pathing;

import com.soulmate.ai.pathing.AStarPathfinder;
import com.soulmate.ai.pathing.DynamicPathPenalties;
import com.soulmate.ai.pathing.PathCosts;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.pathing.CellType;
import com.soulmate.api.pathing.TerrainView;
import com.soulmate.core.component.InventoryComponent;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.util.SoulMateTags;
import com.soulmate.core.world.WorldPerceptionService;
import com.soulmate.core.world.WorldPermissionService;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.MagmaBlock;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Cached, zero-allocation-per-lookup {@link TerrainView} adapter over a real Minecraft {@link ServerLevel}.
 */
public final class MinecraftTerrainView implements TerrainView {
	private static final CellType[] CELL_TYPES = CellType.values();
	private static final byte CACHE_MISS = -1;

	private final CompanionEntity companion;
	private ServerLevel level;
	private final ScaffoldTracker scaffolds;
	private final DynamicPathPenalties failureHeatmap;
	private List<DynamicPathPenalties.ThreatZone> threatZones;
	private long gameTime;
	private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
	private final Long2ByteOpenHashMap cache = new Long2ByteOpenHashMap(512);

	private int lastChunkX = Integer.MIN_VALUE;
	private int lastChunkZ = Integer.MIN_VALUE;
	private LevelChunk lastChunk = null;
	private int lastSectionIdx = Integer.MIN_VALUE;
	private LevelChunkSection lastSection = null;

	public MinecraftTerrainView(CompanionEntity companion, ServerLevel level) {
		this(companion, level, companion.navigationService().scaffolds(), companion.navigationService().failureHeatmap(), true);
	}

	public MinecraftTerrainView(CompanionEntity companion, ServerLevel level, ScaffoldTracker scaffolds) {
		this(companion, level, scaffolds, null, false);
	}

	public MinecraftTerrainView(
			CompanionEntity companion,
			ServerLevel level,
			ScaffoldTracker scaffolds,
			DynamicPathPenalties failureHeatmap,
			boolean sampleThreats) {
		this.companion = companion;
		this.level = level;
		this.scaffolds = scaffolds;
		this.failureHeatmap = failureHeatmap;
		this.gameTime = level.getGameTime();
		this.threatZones = sampleThreats ? snapshotThreatZones(companion, level) : List.of();
		this.cache.defaultReturnValue(CACHE_MISS);
	}

	/**
	 * Resets this view for reuse without reallocating the backing {@link Long2ByteOpenHashMap}.
	 * If invoked again on the exact same level and game tick without threats, preserves hot cell cache entries.
	 */
	public void reset(ServerLevel newLevel, boolean sampleThreats) {
		long now = newLevel.getGameTime();
		boolean changedTickOrLevel = (this.level != newLevel) || (this.gameTime != now);
		this.level = newLevel;
		this.gameTime = now;
		if (changedTickOrLevel) {
			this.cache.clear();
			this.lastChunkX = Integer.MIN_VALUE;
			this.lastChunkZ = Integer.MIN_VALUE;
			this.lastChunk = null;
			this.lastSectionIdx = Integer.MIN_VALUE;
			this.lastSection = null;
		}
		this.threatZones = sampleThreats ? snapshotThreatZones(companion, newLevel) : List.of();
	}

	private static List<DynamicPathPenalties.ThreatZone> snapshotThreatZones(CompanionEntity companion, ServerLevel level) {
		AABB box = companion.getBoundingBox().inflate(18.0, 6.0, 18.0);
		List<Creeper> creepers = level.getEntitiesOfClass(Creeper.class, box, c -> c.isAlive() && !c.isRemoved());
		if (creepers.isEmpty()) {
			return List.of();
		}
		List<DynamicPathPenalties.ThreatZone> zones = new ArrayList<>(creepers.size());
		for (int i = 0; i < creepers.size(); i++) {
			Creeper creeper = creepers.get(i);
			boolean swelling = creeper.getSwellDir() > 0 || creeper.isIgnited();
			double radius = swelling ? 6.0 : 4.2;
			double peak = swelling ? 45.0 : 18.0;
			zones.add(new DynamicPathPenalties.ThreatZone(creeper.getX(), creeper.getY(), creeper.getZ(), radius, peak));
		}
		return zones;
	}

	@Override
	public double extraPenaltyAt(int x, int y, int z) {
		double penalty = failureHeatmap != null ? failureHeatmap.penaltyAt(x, y, z, gameTime) : 0.0;
		if (!threatZones.isEmpty()) {
			penalty += DynamicPathPenalties.sumThreatPenalties(threatZones, x, y, z);
		}
		return penalty;
	}

	private LevelChunk getLoadedChunk(int blockX, int blockZ) {
		int cx = blockX >> 4;
		int cz = blockZ >> 4;
		if (cx == lastChunkX && cz == lastChunkZ) {
			return lastChunk;
		}
		lastChunkX = cx;
		lastChunkZ = cz;
		lastChunk = level.getChunkSource().getChunkNow(cx, cz);
		lastSectionIdx = Integer.MIN_VALUE;
		lastSection = null;
		return lastChunk;
	}

	private BlockState getBlockStateFast(LevelChunk chunk, int x, int y, int z) {
		int sectionIdx = chunk.getSectionIndex(y);
		LevelChunkSection section;
		if (sectionIdx == lastSectionIdx && lastSection != null) {
			section = lastSection;
		} else {
			section = chunk.getSection(sectionIdx);
			lastSectionIdx = sectionIdx;
			lastSection = section;
		}
		if (section.hasOnlyAir()) {
			return Blocks.AIR.defaultBlockState();
		}
		return section.getBlockState(x & 15, y & 15, z & 15);
	}

	@Override
	public boolean isLoaded(int x, int y, int z) {
		if (y < level.getMinY() || y >= level.getMaxY()) {
			return false;
		}
		return getLoadedChunk(x, z) != null;
	}

	@Override
	public CellType cellAt(int x, int y, int z) {
		if (y < level.getMinY() || y >= level.getMaxY()) {
			return CellType.HAZARD;
		}
		long key = AStarPathfinder.packPos(x, y, z);
		byte cached = cache.get(key);
		if (cached != CACHE_MISS) {
			return CELL_TYPES[cached];
		}
		LevelChunk chunk = getLoadedChunk(x, z);
		if (chunk == null) {
			return CellType.SOLID;
		}
		int sectionIdx = chunk.getSectionIndex(y);
		LevelChunkSection section;
		if (sectionIdx == lastSectionIdx && lastSection != null) {
			section = lastSection;
		} else {
			section = chunk.getSection(sectionIdx);
			lastSectionIdx = sectionIdx;
			lastSection = section;
		}
		if (section.hasOnlyAir()) {
			cache.put(key, (byte) CellType.AIR.ordinal());
			return CellType.AIR;
		}
		BlockState state = section.getBlockState(x & 15, y & 15, z & 15);
		CellType classified;
		if (state.isAir()) {
			classified = CellType.AIR;
		} else {
			cursor.set(x, y, z);
			classified = classify(state, cursor);
		}
		cache.put(key, (byte) classified.ordinal());
		return classified;
	}

	private CellType classify(BlockState state, BlockPos pos) {
		FluidState fluid = state.getFluidState();
		if (!fluid.isEmpty()) {
			if (fluid.is(FluidTags.LAVA)) {
				return CellType.HAZARD;
			}
			if (fluid.is(FluidTags.WATER)) {
				return CellType.WATER;
			}
		}
		Block block = state.getBlock();
		// Ultra-fast path for common full opaque solid blocks (stone, dirt, grass, sand, logs, planks)
		if (state.isSolidRender()
				&& !(block instanceof MagmaBlock)
				&& !(block instanceof PowderSnowBlock)
				&& !(block instanceof DoorBlock)
				&& !(block instanceof FenceGateBlock)) {
			return CellType.SOLID;
		}
		if (block instanceof FireBlock
				|| block instanceof CampfireBlock
				|| block instanceof CactusBlock
				|| block instanceof SweetBerryBushBlock
				|| block instanceof MagmaBlock
				|| block instanceof PowderSnowBlock
				|| state.is(Blocks.WITHER_ROSE)) {
			return CellType.HAZARD;
		}
		if (block instanceof DoorBlock door) {
			if (door.isOpen(state)) {
				return CellType.AIR;
			}
			return door.type().canOpenByHand() ? CellType.WOODEN_DOOR : CellType.IRON_DOOR;
		}
		if (block instanceof FenceGateBlock) {
			return state.getValue(FenceGateBlock.OPEN) ? CellType.AIR : CellType.FENCE_GATE;
		}
		if (state.is(BlockTags.FENCES) || state.is(BlockTags.WALLS)) {
			return CellType.FENCE;
		}
		if (state.is(BlockTags.CLIMBABLE)) {
			return CellType.CLIMBABLE;
		}
		if (state.getCollisionShape(level, pos).isEmpty()) {
			return CellType.AIR;
		}
		return CellType.SOLID;
	}

	@Override
	public double breakCostAt(int x, int y, int z) {
		if (y < level.getMinY() || y >= level.getMaxY()) {
			return Double.POSITIVE_INFINITY;
		}
		LevelChunk chunk = getLoadedChunk(x, z);
		if (chunk == null) {
			return Double.POSITIVE_INFINITY;
		}
		BlockState state = getBlockStateFast(chunk, x, y, z);
		if (state.isAir()) {
			return 0.0;
		}
		cursor.set(x, y, z);
		boolean isScaffold = scaffolds != null && scaffolds.contains(x, y, z, gameTime);
		boolean isLeaves = state.is(BlockTags.LEAVES);
		// Anti-griefing fast path: navigation may only break own scaffolds, leaves, or #soulmate:path_breakable
		if (!isScaffold && !isLeaves && !state.is(SoulMateTags.PATH_BREAKABLE)) {
			return Double.POSITIVE_INFINITY;
		}
		if (!WorldPermissionService.canBreakBlock(companion, level, cursor, state)) {
			return Double.POSITIVE_INFINITY;
		}
		// Companion's own temporary pillar/bridge blocks are heavily discounted so it cleans up behind itself
		if (isScaffold) {
			return PathCosts.SCAFFOLD_BREAK_COST;
		}
		// Never dig through blocks near the remembered home base (except own scaffolds / leaves)
		if (!isLeaves) {
			Optional<BlockPos3i> homeOpt = companion.brain().spatialMemory().homeAnchor();
			if (homeOpt.isPresent()) {
				BlockPos3i home = homeOpt.get();
				int dx = x - home.x(), dy = y - home.y(), dz = z - home.z();
				if (dx * dx + dy * dy + dz * dz <= 36) {
					return Double.POSITIVE_INFINITY;
				}
			}
		}
		float hardness = state.getDestroySpeed(level, cursor);
		if (hardness < 0.0f || hardness > 12.0f) {
			return Double.POSITIVE_INFINITY;
		}
		if (state.requiresCorrectToolForDrops() && !hasHarvestTool(state)) {
			return Double.POSITIVE_INFINITY;
		}
		if (isLeaves) {
			return 0.5;
		}
		return 1.5 + hardness * 2.0;
	}

	private boolean hasHarvestTool(BlockState state) {
		if (companion.getMainHandItem().isCorrectToolForDrops(state)) {
			return true;
		}
		InventoryComponent inv = companion.inventory();
		for (int i = 0; i < InventoryComponent.SIZE; i++) {
			ItemStack stack = inv.getSlot(i);
			if (!stack.isEmpty() && stack.isCorrectToolForDrops(state)) {
				return true;
			}
		}
		return false;
	}

	@Override
	public Optional<BlockPos3i> findDoorActivator(int doorX, int doorY, int doorZ) {
		BlockPos3i best = null;
		int bestDistSq = Integer.MAX_VALUE;
		for (int dy = -1; dy <= 2; dy++) {
			for (int dx = -2; dx <= 2; dx++) {
				for (int dz = -2; dz <= 2; dz++) {
					int ax = doorX + dx;
					int ay = doorY + dy;
					int az = doorZ + dz;
					if (ay < level.getMinY() || ay >= level.getMaxY()) {
						continue;
					}
					cursor.set(ax, ay, az);
					if (!level.isLoaded(cursor)) {
						continue;
					}
					Block b = level.getBlockState(cursor).getBlock();
					if (b instanceof ButtonBlock || b instanceof LeverBlock) {
						int dSq = dx * dx + dy * dy + dz * dz;
						if (dSq < bestDistSq) {
							bestDistSq = dSq;
							best = new BlockPos3i(ax, ay, az);
						}
					}
				}
			}
		}
		return Optional.ofNullable(best);
	}

	@Override
	public boolean hasLineOfSight(
			int fromX, int fromY, int fromZ,
			int targetX, int targetY, int targetZ,
			boolean allowThroughLeaves) {
		Vec3 eyePos = new Vec3(fromX + 0.5, fromY + 1.62, fromZ + 0.5);
		BlockPos targetPos = new BlockPos(targetX, targetY, targetZ);
		return WorldPerceptionService.hasLineOfSightFromEye(companion, level, eyePos, targetPos, allowThroughLeaves);
	}
}
