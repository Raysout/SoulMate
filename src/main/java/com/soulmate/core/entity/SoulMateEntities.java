package com.soulmate.core.entity;

import com.soulmate.SoulMateMod;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

public final class SoulMateEntities {
	public static final Identifier COMPANION_ID = SoulMateMod.id("companion");
	public static final ResourceKey<EntityType<?>> COMPANION_KEY =
			ResourceKey.create(Registries.ENTITY_TYPE, COMPANION_ID);

	public static final EntityType<CompanionEntity> COMPANION = Registry.register(
			BuiltInRegistries.ENTITY_TYPE,
			COMPANION_ID,
			EntityType.Builder.of(CompanionEntity::new, MobCategory.CREATURE)
					.sized(0.6f, 1.8f)
					.eyeHeight(1.62f)
					.vehicleAttachment(Avatar.DEFAULT_VEHICLE_ATTACHMENT)
					.clientTrackingRange(10)
					.updateInterval(2)
					.build(COMPANION_KEY));

	private SoulMateEntities() {
	}

	public static void register() {
		FabricDefaultAttributeRegistry.register(COMPANION, CompanionEntity.createAttributes());
	}
}
