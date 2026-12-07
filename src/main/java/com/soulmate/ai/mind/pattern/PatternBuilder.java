package com.soulmate.ai.mind.pattern;

import com.soulmate.ai.bt.composite.SequenceNode;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.mind.CompanionEmote;
import com.soulmate.api.mind.Gesture;
import com.soulmate.api.mind.Posture;
import com.soulmate.api.pathing.PathStepStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Pure-Java fluent DSL for authoring multi-step companion behavior patterns in a few readable lines.
 * Automatically enforces Look-Before-Act, per-step timeouts, and clean {@code onStop()} posture/motion resets.
 */
public final class PatternBuilder {
	private final List<BtNode> steps = new ArrayList<>();

	private PatternBuilder() {
	}

	public static PatternBuilder create() {
		return new PatternBuilder();
	}

	public PatternBuilder walkTo(BlockPos3i target, double reach, double speed, long timeoutTicks) {
		Objects.requireNonNull(target, "target");
		steps.add(new WalkToStep(target, reach, speed, timeoutTicks));
		return this;
	}

	public PatternBuilder walkTo(BlockPos3i target, double reach) {
		return walkTo(target, reach, 1.0, 90L);
	}

	public PatternBuilder face(BlockPos3i target) {
		Objects.requireNonNull(target, "target");
		steps.add(new FaceTargetStep(target.x() + 0.5, target.y() + 0.5, target.z() + 0.5));
		return this;
	}

	public PatternBuilder faceOwner() {
		steps.add(ctx -> {
			var social = ctx.companion().social();
			if (!social.isOwnerOnline() || !social.isOwnerInSameDimension()) {
				return BtStatus.FAILURE;
			}
			return ctx.companion().body().focusWorldAction(social.ownerX(), social.ownerEyeY(), social.ownerZ())
					? BtStatus.SUCCESS : BtStatus.RUNNING;
		});
		return this;
	}

	public PatternBuilder posture(Posture posture) {
		Objects.requireNonNull(posture, "posture");
		steps.add(ctx -> {
			ctx.companion().body().setPosture(posture);
			return BtStatus.SUCCESS;
		});
		return this;
	}

	public PatternBuilder gesture(Gesture gesture, int durationTicks) {
		Objects.requireNonNull(gesture, "gesture");
		steps.add(ctx -> {
			ctx.companion().body().playGesture(gesture, durationTicks);
			return BtStatus.SUCCESS;
		});
		return this;
	}

	public PatternBuilder emote(CompanionEmote emote) {
		Objects.requireNonNull(emote, "emote");
		steps.add(ctx -> {
			ctx.companion().body().emitEmote(emote);
			return BtStatus.SUCCESS;
		});
		return this;
	}

	public PatternBuilder waitTicks(long ticks) {
		steps.add(new WaitTicksStep(Math.max(1L, ticks)));
		return this;
	}

	public PatternBuilder action(Consumer<BtContext> sideEffect) {
		Objects.requireNonNull(sideEffect, "sideEffect");
		steps.add(ctx -> {
			sideEffect.accept(ctx);
			return BtStatus.SUCCESS;
		});
		return this;
	}

	public BtNode build() {
		SequenceNode seq = new SequenceNode(List.copyOf(steps));
		return new BtNode() {
			@Override
			public BtStatus tick(BtContext ctx) {
				BtStatus status = seq.tick(ctx);
				if (status != BtStatus.RUNNING) {
					ctx.companion().body().setPosture(Posture.NEUTRAL);
					ctx.companion().motor().stop();
				}
				return status;
			}

			@Override
			public void onStop(BtContext ctx) {
				seq.onStop(ctx);
				ctx.companion().body().setPosture(Posture.NEUTRAL);
				ctx.companion().motor().stop();
			}
		};
	}

	private static final class WalkToStep implements BtNode {
		private final BlockPos3i target;
		private final double reach;
		private final double speed;
		private final long timeoutTicks;
		private long startedAt = Long.MIN_VALUE;

		WalkToStep(BlockPos3i target, double reach, double speed, long timeoutTicks) {
			this.target = target;
			this.reach = Math.max(0.8, reach);
			this.speed = speed;
			this.timeoutTicks = Math.max(20L, timeoutTicks);
		}

		@Override
		public BtStatus tick(BtContext ctx) {
			var body = ctx.companion().body();
			var motor = ctx.companion().motor();
			long now = ctx.gameTime();
			if (startedAt == Long.MIN_VALUE) {
				startedAt = now;
			}
			double dx = (target.x() + 0.5) - body.x();
			double dz = (target.z() + 0.5) - body.z();
			double dy = Math.abs(target.y() - body.y());
			if (dx * dx + dz * dz <= reach * reach && dy <= 1.8) {
				motor.stop();
				startedAt = Long.MIN_VALUE;
				return BtStatus.SUCCESS;
			}
			if (now - startedAt >= timeoutTicks) {
				motor.stop();
				startedAt = Long.MIN_VALUE;
				return BtStatus.FAILURE;
			}
			PathStepStatus status = motor.stepToBlock(
					target.x(), target.y() + 1, target.z(), reach, speed, false, true, false);
			if (status == PathStepStatus.UNREACHABLE) {
				motor.stop();
				startedAt = Long.MIN_VALUE;
				return BtStatus.FAILURE;
			}
			return BtStatus.RUNNING;
		}

		@Override
		public void onStop(BtContext ctx) {
			startedAt = Long.MIN_VALUE;
			ctx.companion().motor().stop();
		}
	}

	private static final class FaceTargetStep implements BtNode {
		private final double x;
		private final double y;
		private final double z;

		FaceTargetStep(double x, double y, double z) {
			this.x = x;
			this.y = y;
			this.z = z;
		}

		@Override
		public BtStatus tick(BtContext ctx) {
			ctx.companion().motor().stop();
			return ctx.companion().body().focusWorldAction(x, y, z) ? BtStatus.SUCCESS : BtStatus.RUNNING;
		}
	}

	private static final class WaitTicksStep implements BtNode {
		private final long duration;
		private long startedAt = Long.MIN_VALUE;

		WaitTicksStep(long duration) {
			this.duration = duration;
		}

		@Override
		public BtStatus tick(BtContext ctx) {
			long now = ctx.gameTime();
			if (startedAt == Long.MIN_VALUE) {
				startedAt = now;
			}
			if (now - startedAt >= duration) {
				startedAt = Long.MIN_VALUE;
				return BtStatus.SUCCESS;
			}
			return BtStatus.RUNNING;
		}

		@Override
		public void onStop(BtContext ctx) {
			startedAt = Long.MIN_VALUE;
		}
	}
}
