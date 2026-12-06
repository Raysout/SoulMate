package com.soulmate.api.appearance;

import com.mojang.serialization.Codec;

public enum SkinModelType {
	WIDE("wide"),
	SLIM("slim");

	public static final Codec<SkinModelType> CODEC = Codec.STRING.xmap(SkinModelType::fromKey, SkinModelType::key);

	private final String key;

	SkinModelType(String key) {
		this.key = key;
	}

	public String key() {
		return key;
	}

	public boolean isSlim() {
		return this == SLIM;
	}

	public static SkinModelType fromKey(String key) {
		return "slim".equalsIgnoreCase(key) ? SLIM : WIDE;
	}
}
