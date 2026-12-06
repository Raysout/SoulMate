package com.soulmate.ai.pathing;

import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.pathing.CellType;
import com.soulmate.api.pathing.TerrainView;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Readable 3D voxel test fixture for Pure-Java A* obstacle tests.
 * Supports building flat floors, walls, pits, bridges, doors, gates, buttons/levers, and multi-layer ASCII maps.
 */
final class TestGridTerrain implements TerrainView {
	private final Map<Long, CellType> cells = new HashMap<>();
	private final Map<Long, Double> breakCosts = new HashMap<>();
	private final Map<Long, BlockPos3i> doorActivators = new HashMap<>();
	private final int minX, maxX, minY, maxY, minZ, maxZ;

	TestGridTerrain(int minX, int maxX, int minY, int maxY, int minZ, int maxZ) {
		this.minX = minX;
		this.maxX = maxX;
		this.minY = minY;
		this.maxY = maxY;
		this.minZ = minZ;
		this.maxZ = maxZ;
	}

	static TestGridTerrain flatFloor(int width, int depth) {
		TestGridTerrain grid = new TestGridTerrain(-2, width + 2, -6, 10, -2, depth + 2);
		grid.fillBox(0, 0, 0, width - 1, 0, depth - 1, CellType.SOLID);
		return grid;
	}

	TestGridTerrain set(int x, int y, int z, CellType type) {
		cells.put(AStarPathfinder.packPos(x, y, z), type);
		return this;
	}

	TestGridTerrain setBreakable(int x, int y, int z, double breakCost) {
		set(x, y, z, CellType.SOLID);
		breakCosts.put(AStarPathfinder.packPos(x, y, z), breakCost);
		return this;
	}

	TestGridTerrain setIronDoorWithActivator(int doorX, int doorY, int doorZ, BlockPos3i activator) {
		set(doorX, doorY, doorZ, CellType.IRON_DOOR);
		set(doorX, doorY + 1, doorZ, CellType.IRON_DOOR);
		doorActivators.put(AStarPathfinder.packPos(doorX, doorY, doorZ), activator);
		return this;
	}

	TestGridTerrain fillBox(int x1, int y1, int z1, int x2, int y2, int z2, CellType type) {
		for (int x = x1; x <= x2; x++) {
			for (int y = y1; y <= y2; y++) {
				for (int z = z1; z <= z2; z++) {
					set(x, y, z, type);
				}
			}
		}
		return this;
	}

	/**
	 * Loads a 2D ASCII slice at height {@code y}:
	 * {@code .} = AIR, {@code #} = SOLID, {@code ~} = WATER, {@code L} = HAZARD (lava),
	 * {@code F} = FENCE, {@code G} = FENCE_GATE, {@code D} = WOODEN_DOOR, {@code I} = IRON_DOOR, {@code H} = CLIMBABLE.
	 */
	TestGridTerrain applyAsciiLayer(int y, String... rows) {
		for (int z = 0; z < rows.length; z++) {
			String row = rows[z];
			for (int x = 0; x < row.length(); x++) {
				CellType type = switch (row.charAt(x)) {
					case '#' -> CellType.SOLID;
					case '~' -> CellType.WATER;
					case 'L' -> CellType.HAZARD;
					case 'F' -> CellType.FENCE;
					case 'G' -> CellType.FENCE_GATE;
					case 'D' -> CellType.WOODEN_DOOR;
					case 'I' -> CellType.IRON_DOOR;
					case 'H' -> CellType.CLIMBABLE;
					default -> CellType.AIR;
				};
				set(x, y, z, type);
			}
		}
		return this;
	}

	@Override
	public CellType cellAt(int x, int y, int z) {
		return cells.getOrDefault(AStarPathfinder.packPos(x, y, z), CellType.AIR);
	}

	@Override
	public boolean isLoaded(int x, int y, int z) {
		return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
	}

	@Override
	public double breakCostAt(int x, int y, int z) {
		return breakCosts.getOrDefault(AStarPathfinder.packPos(x, y, z), Double.POSITIVE_INFINITY);
	}

	@Override
	public Optional<BlockPos3i> findDoorActivator(int doorX, int doorY, int doorZ) {
		return Optional.ofNullable(doorActivators.get(AStarPathfinder.packPos(doorX, doorY, doorZ)));
	}
}
