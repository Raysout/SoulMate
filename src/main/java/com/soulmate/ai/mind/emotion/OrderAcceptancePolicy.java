package com.soulmate.ai.mind.emotion;

import com.soulmate.api.CompanionView;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.event.SoulMateEvents;
import com.soulmate.api.mind.emotion.OrderRefusalReason;
import com.soulmate.feature.requests.AskForHelpRequest;

/**
 * Hooks {@link SoulMateEvents#onBeforeTaskStart} and {@link SoulMateEvents#onBeforeRequestEvaluate}
 * so companions refuse non-emergency orders when {@code OFFENDED}, {@code ANGRY}, or in {@code DEPRESSION/BURNOUT}.
 */
public final class OrderAcceptancePolicy {
	private static volatile boolean registered = false;

	private OrderAcceptancePolicy() {
	}

	public static synchronized void registerHooks() {
		if (registered) {
			return;
		}
		registered = true;

		SoulMateEvents.onBeforeTaskStart((view, task) -> evaluateAndNotify(view, false));
		SoulMateEvents.onBeforeRequestEvaluate((view, req) -> {
			boolean emergency = req != null && AskForHelpRequest.ID.equals(req.requestId());
			return evaluateAndNotify(view, emergency);
		});
	}

	public static boolean evaluateAndNotify(CompanionView view, boolean isEmergency) {
		if (view == null) {
			return true;
		}
		EmotionPersonalityMemory mem = view.mind().memories().get(EmotionPersonalityMemory.TYPE);
		OrderRefusalReason reason = mem.evaluateOrderRefusal(isEmergency);
		if (!reason.isRefused()) {
			return true;
		}
		view.social().playVoice(VoiceEvent.DECLINE);
		view.social().notifyOwnerLocalized(reason.translationKey());
		return false;
	}
}
