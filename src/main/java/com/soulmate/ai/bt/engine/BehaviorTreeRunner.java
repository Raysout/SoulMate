package com.soulmate.ai.bt.engine;

import com.soulmate.ai.bt.composite.PrioritySelectorNode;
import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BtBlackboard;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.bt.CompanionSensor;

import java.util.List;

/**
 * Throttled Behavior Tree executor with adaptive LOD interval and scheduled sensor updates.
 */
public final class BehaviorTreeRunner {
	private static final int ACTIVE_ORDER_INTERVAL_TICKS = 2;
	private static final int NEAR_INTERVAL_TICKS = 4;
	private static final int FAR_INTERVAL_TICKS = 12;
	private static final double NEAR_OWNER_DIST_SQ = 32.0 * 32.0;

	private final PrioritySelectorNode root;
	private final List<CompanionSensor> sensors;
	private final long[] sensorNextRun;
	private final int phaseOffset;
	private final Blackboard blackboard = new Blackboard();
	private final BtDebugger debugger = new BtDebugger();

	private long lastRunGameTime = -1L;
	private long nextAllowedGameTime = 0L;

	public BehaviorTreeRunner(PrioritySelectorNode root, List<CompanionSensor> sensors) {
		this(root, sensors, 0);
	}

	public BehaviorTreeRunner(PrioritySelectorNode root, List<CompanionSensor> sensors, int phaseOffset) {
		this.root = root;
		this.sensors = List.copyOf(sensors);
		this.sensorNextRun = new long[this.sensors.size()];
		this.phaseOffset = Math.max(0, phaseOffset);
	}

	public void tick(CompanionView view, long gameTime) {
		if (gameTime < nextAllowedGameTime) {
			return;
		}
		long deltaTicks = (lastRunGameTime < 0L) ? 1L : Math.max(1L, gameTime - lastRunGameTime);
		lastRunGameTime = gameTime;

		int lodInterval = computeLodInterval(view);
		nextAllowedGameTime = nextPhaseAlignedTick(gameTime, lodInterval, phaseOffset);

		BtContext ctx = new SimpleBtContext(view, blackboard, gameTime, deltaTicks);
		runDueSensors(ctx, gameTime);

		BtStatus status = root.tick(ctx);
		debugger.recordTick(
				root.lastActiveId(),
				root.lastActiveNodeName(),
				status,
				gameTime,
				deltaTicks,
				lodInterval);
	}

	public void stopAll(CompanionView view, long gameTime) {
		BtContext ctx = new SimpleBtContext(view, blackboard, gameTime, 1L);
		root.onStop(ctx);
	}

	/**
	 * Immediately wakes the throttled BT so urgent events (e.g. taking damage) are processed on the very next tick
	 * instead of waiting for {@code FAR_INTERVAL_TICKS}.
	 */
	public void wakeUp() {
		this.nextAllowedGameTime = 0L;
	}

	private void runDueSensors(BtContext ctx, long gameTime) {
		for (int i = 0; i < sensors.size(); i++) {
			CompanionSensor sensor = sensors.get(i);
			if (gameTime >= sensorNextRun[i]) {
				sensor.sense(ctx);
				int interval = Math.max(1, sensor.intervalTicks());
				sensorNextRun[i] = nextPhaseAlignedTick(gameTime, interval, phaseOffset + i);
			}
		}
	}

	private static long nextPhaseAlignedTick(long gameTime, int interval, int phase) {
		if (phase <= 0 || interval <= 1) {
			return gameTime + interval;
		}
		long mod = (gameTime + phase) % interval;
		long step = interval - mod;
		return gameTime + (step <= 0L ? interval : step);
	}

	private static int computeLodInterval(CompanionView view) {
		if (view.social().isOwnerOnline() && view.social().isOwnerInSameDimension() && view.social().distanceToOwnerSq() <= NEAR_OWNER_DIST_SQ) {
			// Higher responsiveness (10 Hz) while executing an explicit order/request so step transitions feel crisp
			if (view.orders().activeTask().isPresent() || view.orders().activeRequest().isPresent()) {
				return ACTIVE_ORDER_INTERVAL_TICKS;
			}
			return NEAR_INTERVAL_TICKS;
		}
		return FAR_INTERVAL_TICKS;
	}

	public Blackboard blackboard() {
		return blackboard;
	}

	public BtDebugger debugger() {
		return debugger;
	}

	private record SimpleBtContext(
			CompanionView companion,
			BtBlackboard blackboard,
			long gameTime,
			long deltaTicks) implements BtContext {
	}
}
