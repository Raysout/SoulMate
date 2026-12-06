package com.soulmate.core.util;

import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Lightweight tick-based delayed task scheduler for the server thread.
 * Used for the mandatory 10-tick delay after Fabric JOIN events and companion respawn cooldowns.
 */
public final class ServerTaskScheduler {
	private static final class ScheduledTask {
		long executeAtTick;
		final Consumer<MinecraftServer> action;

		ScheduledTask(long executeAtTick, Consumer<MinecraftServer> action) {
			this.executeAtTick = executeAtTick;
			this.action = action;
		}
	}

	private static final List<ScheduledTask> PENDING = new ArrayList<>();
	private static long serverTickCounter = 0L;

	private ServerTaskScheduler() {
	}

	public static void schedule(int delayTicks, Consumer<MinecraftServer> action) {
		Objects.requireNonNull(action, "action");
		long targetTick = serverTickCounter + Math.max(0, delayTicks);
		PENDING.add(new ScheduledTask(targetTick, action));
	}

	public static void tick(MinecraftServer server) {
		serverTickCounter++;
		if (PENDING.isEmpty()) {
			return;
		}
		List<Consumer<MinecraftServer>> due = null;
		Iterator<ScheduledTask> it = PENDING.iterator();
		while (it.hasNext()) {
			ScheduledTask task = it.next();
			if (serverTickCounter >= task.executeAtTick) {
				if (due == null) {
					due = new ArrayList<>(4);
				}
				due.add(task.action);
				it.remove();
			}
		}
		if (due != null) {
			for (int i = 0; i < due.size(); i++) {
				due.get(i).accept(server);
			}
		}
	}

	public static void clear() {
		PENDING.clear();
		serverTickCounter = 0L;
	}
}
