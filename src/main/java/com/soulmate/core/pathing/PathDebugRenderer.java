package com.soulmate.core.pathing;

import com.soulmate.api.pathing.MoveStep;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;

import java.util.List;

/**
 * Renders live 3D A* path particles for {@code /companion pathdebug}.
 */
public final class PathDebugRenderer {
	private PathDebugRenderer() {
	}

	public static void spawnPathParticles(ServerLevel level, List<MoveStep> steps) {
		int limit = Math.min(steps.size(), 24);
		for (int i = 0; i < limit; i++) {
			MoveStep step = steps.get(i);
			ParticleOptions particle = switch (step.kind()) {
				case WALK, DIAGONAL -> ParticleTypes.HAPPY_VILLAGER;
				case STEP_UP, JUMP_GAP, CLIMB -> ParticleTypes.CRIT;
				case DROP_DOWN -> ParticleTypes.MYCELIUM;
				case SWIM -> ParticleTypes.SPLASH;
				case OPEN_DOOR, OPEN_GATE, ACTIVATE_DOOR -> ParticleTypes.ENCHANT;
				case PLACE_BRIDGE, PILLAR_UP, BREAK_WALK, DESCEND_BREAK -> ParticleTypes.FLAME;
			};
			level.sendParticles(particle, step.x() + 0.5, step.y() + 0.35, step.z() + 0.5, 1, 0.05, 0.05, 0.05, 0.0);
		}
	}
}
