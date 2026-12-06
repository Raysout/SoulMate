package com.soulmate.api.appearance;

import com.mojang.serialization.Codec;

/**
 * Core companion voice trigger events.
 * Every {@link VoicePack} maps these events to mono OGG sound assets.
 */
public enum VoiceEvent {
	GREETING("greeting"),
	AGREE("agree"),
	TASK_DONE("task_done"),
	DECLINE("decline"),
	HURT("hurt");

	public static final Codec<VoiceEvent> CODEC = Codec.STRING.xmap(VoiceEvent::fromKey, VoiceEvent::key);

	private final String key;

	VoiceEvent(String key) {
		this.key = key;
	}

	public String key() {
		return key;
	}

	public static VoiceEvent fromKey(String key) {
		for (VoiceEvent event : values()) {
			if (event.key.equals(key)) {
				return event;
			}
		}
		return GREETING;
	}
}
