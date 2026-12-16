package com.soulmate.client.interaction;

import com.soulmate.api.interaction.CompanionHitZone;
import com.soulmate.config.SoulMateConfig;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.interaction.CompanionHitZoneResolver;
import com.soulmate.network.CompanionTactileC2SPayload;
import com.soulmate.network.SoulMateNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/**
 * 20 Hz client controller for interactive LMB-hold + aim-movement tactile interactions
 * (pet head, pinch cheek, pat shoulder, ruffle hair) plus floating emotion-feedback chips.
 */
public final class TactileInteractionClientController {
	private static final double MAX_DIST_SQ = 3.2 * 3.2;
	private static final long FEEDBACK_DURATION_MS = 2800L;

	public record FeedbackChip(String translationKey, int accentRgb, long expiresAtMs) {
	}

	private static Identifier hoveredInteraction = null;
	private static int hoveredEntityId = -1;
	private static float progress = 0.0f;
	private static boolean sentMidStroke = false;
	private static float lastPlayerYaw = 0.0f;
	private static float lastPlayerPitch = 0.0f;
	private static volatile FeedbackChip activeFeedback = null;

	private TactileInteractionClientController() {
	}

	public static Identifier hoveredInteraction() {
		return hoveredInteraction;
	}

	public static float progress() {
		return progress;
	}

	public static FeedbackChip activeFeedback() {
		FeedbackChip chip = activeFeedback;
		if (chip != null && System.currentTimeMillis() > chip.expiresAtMs()) {
			activeFeedback = null;
			return null;
		}
		return chip;
	}

	public static void showFeedback(String translationKey, int accentRgb) {
		if (translationKey != null && !translationKey.isBlank()) {
			activeFeedback = new FeedbackChip(translationKey, accentRgb, System.currentTimeMillis() + FEEDBACK_DURATION_MS);
		}
	}

	public static void clear() {
		hoveredInteraction = null;
		hoveredEntityId = -1;
		progress = 0.0f;
		sentMidStroke = false;
		activeFeedback = null;
	}

	public static void tick(Minecraft mc) {
		if (mc == null || mc.player == null || mc.level == null || mc.gui.screen() != null) {
			resetAim();
			return;
		}
		var cfg = SoulMateConfig.current().interactionsAndAnim();
		if (!cfg.tactileLmbInteractionsEnabled()) {
			resetAim();
			return;
		}
		if (cfg.tactileRequireEmptyHand() && !mc.player.getMainHandItem().isEmpty()) {
			resetAim();
			return;
		}
		if (!(mc.hitResult instanceof EntityHitResult ehr)
				|| !(ehr.getEntity() instanceof CompanionEntity companion)
				|| !companion.isAlive()
				|| !companion.isOwnedBy(mc.player)
				|| mc.player.distanceToSqr(companion) > MAX_DIST_SQ) {
			resetAim();
			return;
		}

		Vec3 hit = ehr.getLocation();
		double relY = hit.y - companion.getY();
		double dx = hit.x - companion.getX();
		double dz = hit.z - companion.getZ();
		double yawRad = Math.toRadians(companion.getYRot());
		double fwdX = -Math.sin(yawRad);
		double fwdZ = Math.cos(yawRad);
		double localForward = dx * fwdX + dz * fwdZ;
		double localLateral = Math.abs(dx * fwdZ - dz * fwdX);

		CompanionHitZone zone = CompanionHitZoneResolver.classify(relY, companion.getBbHeight(), localForward, localLateral);
		Optional<Identifier> interOpt = CompanionHitZoneResolver.tactileInteractionFor(zone);
		if (interOpt.isEmpty()) {
			resetAim();
			return;
		}

		Identifier interId = interOpt.get();
		if (!interId.equals(hoveredInteraction) || companion.getId() != hoveredEntityId) {
			hoveredInteraction = interId;
			hoveredEntityId = companion.getId();
			progress = 0.0f;
			sentMidStroke = false;
			lastPlayerYaw = mc.player.getYRot();
			lastPlayerPitch = mc.player.getXRot();
		}

		if (mc.options.keyAttack.isDown()) {
			float dYaw = Math.abs(mc.player.getYRot() - lastPlayerYaw);
			float dPitch = Math.abs(mc.player.getXRot() - lastPlayerPitch);
			lastPlayerYaw = mc.player.getYRot();
			lastPlayerPitch = mc.player.getXRot();

			// Aim movement accelerates stroke progress; holding LMB also progresses smoothly
			float delta = 0.045f + Math.min(0.14f, (dYaw + dPitch) * 0.012f);
			progress = Math.min(1.0f, progress + delta);

			if (!sentMidStroke && progress >= 0.40f) {
				sentMidStroke = true;
				sendTactile(companion.getId(), interId, progress);
			}
			if (progress >= 1.0f) {
				sendTactile(companion.getId(), interId, 1.0f);
				progress = 0.0f;
				sentMidStroke = false;
			}
		} else {
			progress = Math.max(0.0f, progress - 0.10f);
			if (progress <= 0.01f) {
				sentMidStroke = false;
			}
			lastPlayerYaw = mc.player.getYRot();
			lastPlayerPitch = mc.player.getXRot();
		}
	}

	private static void sendTactile(int entityId, Identifier interId, float prog) {
		if (ClientPlayNetworking.canSend(CompanionTactileC2SPayload.TYPE)) {
			ClientPlayNetworking.send(new CompanionTactileC2SPayload(
					SoulMateNetworking.PROTOCOL_VERSION, entityId, interId, prog));
		}
	}

	private static void resetAim() {
		hoveredInteraction = null;
		hoveredEntityId = -1;
		progress = 0.0f;
		sentMidStroke = false;
	}
}
