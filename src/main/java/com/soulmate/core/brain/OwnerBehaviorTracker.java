package com.soulmate.core.brain;

import com.soulmate.api.mind.OwnerHeldCategory;
import com.soulmate.core.component.ItemPolicy;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Lightweight 20 Hz temporal observer of the owner's behavior (AFK duration, held item category,
 * repeated jumps, and time spent apart). Zero allocations per tick.
 */
public final class OwnerBehaviorTracker {
	private final PureTracker tracker = new PureTracker();
	private OwnerHeldCategory heldCategory = OwnerHeldCategory.NONE;

	public void tick(ServerPlayer owner, boolean ownerPresent, long gameTime) {
		if (!ownerPresent || owner == null) {
			tracker.sample(false, 0.0, 0.0, 0.0, 0.0f, 0.0f, true, gameTime);
			heldCategory = OwnerHeldCategory.NONE;
			return;
		}
		tracker.sample(
				true,
				owner.getX(),
				owner.getY(),
				owner.getZ(),
				owner.getYRot(),
				owner.getXRot(),
				owner.onGround(),
				gameTime);
		heldCategory = classifyHeldItem(owner.getMainHandItem());
	}

	public long afkTicks() {
		return tracker.afkTicks();
	}

	public int repeatedJumpCount() {
		return tracker.repeatedJumpCount();
	}

	public OwnerHeldCategory heldCategory() {
		return heldCategory;
	}

	public void reset() {
		tracker.reset();
		heldCategory = OwnerHeldCategory.NONE;
	}

	private static OwnerHeldCategory classifyHeldItem(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return OwnerHeldCategory.NONE;
		}
		if (ItemPolicy.isEdible(stack)) {
			return OwnerHeldCategory.FOOD;
		}
		if (stack.is(Items.TORCH) || stack.is(Items.SOUL_TORCH)
				|| stack.is(Items.LANTERN) || stack.is(Items.SOUL_LANTERN)) {
			return OwnerHeldCategory.TORCH;
		}
		if (stack.getItem() instanceof BlockItem blockItem
				&& blockItem.getBlock().defaultBlockState().is(BlockTags.FLOWERS)) {
			return OwnerHeldCategory.FLOWER;
		}
		if (ItemPolicy.weaponAttackDamage(stack) >= 4.0f) {
			return OwnerHeldCategory.WEAPON;
		}
		if (ItemPolicy.isEquipmentOrTool(stack)) {
			return OwnerHeldCategory.TOOL;
		}
		if (stack.getItem() instanceof BlockItem) {
			return OwnerHeldCategory.BLOCK;
		}
		return OwnerHeldCategory.OTHER;
	}

	/**
	 * Pure-Java temporal tracker (100% JUnit-testable without Minecraft entities).
	 */
	public static final class PureTracker {
		private static final double MOVE_EPS_SQ = 0.02 * 0.02;
		private static final float ROT_EPS_DEG = 1.5f;
		private static final long JUMP_BURST_WINDOW_TICKS = 45L;

		private double lastX = Double.NaN;
		private double lastY = Double.NaN;
		private double lastZ = Double.NaN;
		private float lastYaw = Float.NaN;
		private float lastPitch = Float.NaN;
		private boolean wasOnGround = true;
		private long lastActiveTick = Long.MIN_VALUE;
		private long afkTicks = 0L;
		private long lastJumpTick = Long.MIN_VALUE;
		private int repeatedJumps = 0;

		public void sample(
				boolean present,
				double x, double y, double z,
				float yaw, float pitch,
				boolean onGround,
				long gameTime) {
			if (!present) {
				afkTicks = 0L;
				repeatedJumps = 0;
				lastActiveTick = Long.MIN_VALUE;
				return;
			}
			if (Double.isNaN(lastX)) {
				lastX = x;
				lastY = y;
				lastZ = z;
				lastYaw = yaw;
				lastPitch = pitch;
				wasOnGround = onGround;
				lastActiveTick = gameTime;
				afkTicks = 0L;
				return;
			}
			double dx = x - lastX;
			double dy = y - lastY;
			double dz = z - lastZ;
			boolean moved = dx * dx + dy * dy + dz * dz > MOVE_EPS_SQ;
			boolean rotated = Math.abs(yaw - lastYaw) > ROT_EPS_DEG || Math.abs(pitch - lastPitch) > ROT_EPS_DEG;

			if (wasOnGround && !onGround && dy > 0.05) {
				if (lastJumpTick != Long.MIN_VALUE && gameTime - lastJumpTick <= JUMP_BURST_WINDOW_TICKS) {
					repeatedJumps++;
				} else {
					repeatedJumps = 1;
				}
				lastJumpTick = gameTime;
			} else if (lastJumpTick != Long.MIN_VALUE && gameTime - lastJumpTick > JUMP_BURST_WINDOW_TICKS) {
				repeatedJumps = 0;
			}
			wasOnGround = onGround;

			if (moved || rotated) {
				lastX = x;
				lastY = y;
				lastZ = z;
				lastYaw = yaw;
				lastPitch = pitch;
				lastActiveTick = gameTime;
				afkTicks = 0L;
			} else if (lastActiveTick != Long.MIN_VALUE) {
				afkTicks = Math.max(0L, gameTime - lastActiveTick);
			}
		}

		public long afkTicks() {
			return afkTicks;
		}

		public int repeatedJumpCount() {
			return repeatedJumps;
		}

		public void reset() {
			lastX = Double.NaN;
			lastY = Double.NaN;
			lastZ = Double.NaN;
			lastYaw = Float.NaN;
			lastPitch = Float.NaN;
			wasOnGround = true;
			lastActiveTick = Long.MIN_VALUE;
			afkTicks = 0L;
			lastJumpTick = Long.MIN_VALUE;
			repeatedJumps = 0;
		}
	}
}
