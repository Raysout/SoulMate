package com.soulmate.core.interaction;

import com.soulmate.api.interaction.CompanionHitZone;
import com.soulmate.api.interaction.CompanionInteractionDefinition;
import net.minecraft.resources.Identifier;

import java.util.Optional;

/**
 * Pure-Java hit-zone classifier mapping a crosshair hit point on a companion's bounding box
 * into one of the 4 tactile body zones ({@code HEAD_TOP}, {@code HAIR_BACK}, {@code CHEEK}, {@code SHOULDER})
 * or {@code TORSO}.
 */
public final class CompanionHitZoneResolver {

	private CompanionHitZoneResolver() {
	}

	/**
	 * Classifies a hit point relative to the companion's feet and facing direction.
	 *
	 * @param relY         Hit Y minus entity feet Y (in blocks, typically {@code 0..1.8})
	 * @param entityHeight Total entity height (typically {@code 1.8})
	 * @param localForward Dot product of horizontal hit offset with companion's facing forward vector ({@code > 0} = front/face)
	 * @param localLateral Absolute lateral offset from entity centerline
	 */
	public static CompanionHitZone classify(
			double relY,
			double entityHeight,
			double localForward,
			double localLateral) {
		double h = entityHeight > 0.2 ? entityHeight : 1.8;
		double yFrac = Math.clamp(relY / h, 0.0, 1.0);

		// Crown / top of head (>= 86% height)
		if (yFrac >= 0.86) {
			return CompanionHitZone.HEAD_TOP;
		}
		// Head / face / back-of-hair band (72%..86% height)
		if (yFrac >= 0.72) {
			if (localForward < -0.04) {
				return CompanionHitZone.HAIR_BACK;
			}
			if (localLateral >= 0.08) {
				return CompanionHitZone.CHEEK;
			}
			return CompanionHitZone.HEAD_TOP;
		}
		// Shoulder band (58%..72% height, lateral offset)
		if (yFrac >= 0.58 && localLateral >= 0.14) {
			return CompanionHitZone.SHOULDER;
		}
		return CompanionHitZone.TORSO;
	}

	public static Optional<Identifier> tactileInteractionFor(CompanionHitZone zone) {
		if (zone == null) {
			return Optional.empty();
		}
		return switch (zone) {
			case HEAD_TOP -> Optional.of(CompanionInteractionDefinition.PET_HEAD);
			case HAIR_BACK -> Optional.of(CompanionInteractionDefinition.RUFFLE_HAIR);
			case CHEEK -> Optional.of(CompanionInteractionDefinition.PINCH_CHEEK);
			case SHOULDER -> Optional.of(CompanionInteractionDefinition.PAT_SHOULDER);
			case TORSO -> Optional.empty();
		};
	}
}
