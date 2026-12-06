package com.soulmate.api.appearance;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

import java.util.Objects;

/**
 * Reference to a companion skin resolved by {@link SkinSource}.
 * Examples:
 * - {@code soulmate:preset} with value {@code "steve"} / {@code "alex"} / {@code "aria"} / {@code "kai"}
 * - {@code soulmate:file} with value {@code "<sha256>"}
 * - {@code soulmate:player} with value {@code "<minecraft_username>"}
 */
public record SkinRef(Identifier sourceId, String value, SkinModelType modelType) {
	public static final Codec<SkinRef> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Identifier.CODEC.fieldOf("source_id").forGetter(SkinRef::sourceId),
			Codec.STRING.fieldOf("value").forGetter(SkinRef::value),
			SkinModelType.CODEC.fieldOf("model_type").forGetter(SkinRef::modelType)
	).apply(instance, SkinRef::new));

	public static final StreamCodec<FriendlyByteBuf, SkinRef> STREAM_CODEC = StreamCodec.composite(
			Identifier.STREAM_CODEC, SkinRef::sourceId,
			ByteBufCodecs.stringUtf8(128), SkinRef::value,
			ByteBufCodecs.stringUtf8(16).map(SkinModelType::fromKey, SkinModelType::key), SkinRef::modelType,
			SkinRef::new
	);

	public SkinRef {
		Objects.requireNonNull(sourceId, "sourceId");
		value = value != null ? value.trim() : "";
		Objects.requireNonNull(modelType, "modelType");
	}
}
