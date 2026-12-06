package com.soulmate.core.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.soulmate.SoulMateMod;
import com.soulmate.api.appearance.SkinModelType;
import com.soulmate.api.appearance.SkinRef;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

import java.util.Objects;

public record ProfileComponent(
		String name,
		Identifier genderId,
		Identifier voicePackId,
		SkinRef skinRef,
		boolean configured) {

	public static final int MAX_NAME_LENGTH = 24;
	public static final Identifier GENDER_MALE = SoulMateMod.id("male");
	public static final Identifier GENDER_FEMALE = SoulMateMod.id("female");
	public static final Identifier VOICE_MALE_DEFAULT = SoulMateMod.id("voice_male_default");
	public static final Identifier VOICE_FEMALE_DEFAULT = SoulMateMod.id("voice_female_default");
	public static final Identifier SKIN_SOURCE_PRESET = SoulMateMod.id("preset");
	public static final Identifier SKIN_SOURCE_FILE = SoulMateMod.id("file");
	public static final Identifier SKIN_SOURCE_PLAYER = SoulMateMod.id("player");

	public static final ProfileComponent DEFAULT_UNCONFIGURED = new ProfileComponent(
			"Friend",
			GENDER_MALE,
			VOICE_MALE_DEFAULT,
			new SkinRef(SKIN_SOURCE_PRESET, "steve", SkinModelType.WIDE),
			false);

	public static final Codec<ProfileComponent> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.STRING.fieldOf("name").forGetter(ProfileComponent::name),
			Identifier.CODEC.fieldOf("gender_id").forGetter(ProfileComponent::genderId),
			Identifier.CODEC.fieldOf("voice_pack_id").forGetter(ProfileComponent::voicePackId),
			SkinRef.CODEC.fieldOf("skin_ref").forGetter(ProfileComponent::skinRef),
			Codec.BOOL.fieldOf("configured").forGetter(ProfileComponent::configured)
	).apply(instance, ProfileComponent::new));

	public static final StreamCodec<FriendlyByteBuf, ProfileComponent> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.stringUtf8(MAX_NAME_LENGTH), ProfileComponent::name,
			Identifier.STREAM_CODEC, ProfileComponent::genderId,
			Identifier.STREAM_CODEC, ProfileComponent::voicePackId,
			SkinRef.STREAM_CODEC, ProfileComponent::skinRef,
			ByteBufCodecs.BOOL, ProfileComponent::configured,
			ProfileComponent::new
	);

	public ProfileComponent {
		name = sanitizeName(name);
		Objects.requireNonNull(genderId, "genderId");
		Objects.requireNonNull(voicePackId, "voicePackId");
		Objects.requireNonNull(skinRef, "skinRef");
	}

	public static String sanitizeName(String raw) {
		if (raw == null) {
			return "Friend";
		}
		String trimmed = raw.trim().replaceAll("[\\r\\n\\t]", " ");
		if (trimmed.isEmpty()) {
			return "Friend";
		}
		return trimmed.length() > MAX_NAME_LENGTH ? trimmed.substring(0, MAX_NAME_LENGTH) : trimmed;
	}
}
