package com.soulmate.client.compat.gender;

import com.soulmate.SoulMateMod;
import com.soulmate.client.render.CompanionModel;
import com.soulmate.client.render.CompanionRenderState;
import com.soulmate.compat.gender.FemaleGenderCompatConfig;
import com.soulmate.compat.gender.WildfireGenderCompat;
import com.soulmate.core.entity.CompanionEntity;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Isolated zero-compile-dependency runtime bridge to Wildfire's Female Gender Mod ({@code female_gender_mod} 5.0.0+).
 * <p>
 * Resolves all {@link MethodHandle}s once during client init. When active, female companions get native
 * {@code GenderLayer} + {@code GenderArmorLayer} rendering (skin + outer jacket + contoured chestplate armor),
 * real-time {@code BothBreastsPhysics} ticking, and live customization via {@link FemaleGenderCompatConfig}.
 * If the external mod is absent or has an incompatible API, fails safely so {@code BuiltinFemaleChestLayer} stays active.
 */
public final class WildfireGenderBridge {
	private static final Map<UUID, HolderEntry> HOLDERS = new ConcurrentHashMap<>();

	private static volatile FemaleGenderCompatConfig config = FemaleGenderCompatConfig.DEFAULT;
	private static volatile int configRevision = 1;
	private static volatile boolean loggedRuntimeError = false;

	private static Object genderFemale;
	private static Object genderMale;
	private static RenderStateDataKey<Object> stateDataKey;

	private static MethodHandle newMannequinHolder;
	private static MethodHandle holderGender;
	private static MethodHandle holderBreasts;
	private static MethodHandle holderBreastPhysics;
	private static MethodHandle holderShowInArmor;
	private static MethodHandle configValueUpdate;

	private static MethodHandle breastsBustSize;
	private static MethodHandle breastsXOffset;
	private static MethodHandle breastsYOffset;
	private static MethodHandle breastsZOffset;
	private static MethodHandle breastsCleavage;
	private static MethodHandle breastsPhysicsCfg;

	private static MethodHandle physicsEnabled;
	private static MethodHandle physicsUniboob;
	private static MethodHandle physicsBounce;
	private static MethodHandle physicsFloppiness;

	private static MethodHandle bothPhysicsTick;
	private static MethodHandle newGenderRenderState;
	private static MethodHandle newGenderLayer;
	private static MethodHandle newGenderArmorLayer;

	private WildfireGenderBridge() {
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	public static void initialize() {
		WildfireGenderCompat.setBridgeActive(false);
		if (!WildfireGenderCompat.isLoaded()) {
			return;
		}
		try {
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();

			Class<? extends Enum> genderClass = (Class<? extends Enum>) Class.forName("com.wildfire.api.Gender");
			genderFemale = Enum.valueOf(genderClass, "FEMALE");
			genderMale = Enum.valueOf(genderClass, "MALE");

			Class<?> holderBase = Class.forName("com.wildfire.common.entities.EntityConfigHolder");
			Class<?> avatarHolder = Class.forName("com.wildfire.common.entities.avatars.AbstractAvatarConfigHolder");
			Class<?> mannequinHolder = Class.forName("com.wildfire.common.entities.avatars.MannequinConfigHolder");
			Class<?> configValue = Class.forName("com.wildfire.common.config.value.ConfigValue");
			Class<?> breasts = Class.forName("com.wildfire.common.entities.Breasts");
			Class<?> breastsPhysicsCfgCls = Class.forName("com.wildfire.common.entities.Breasts$Physics");
			Class<?> bothPhysics = Class.forName("com.wildfire.client.physics.BothBreastsPhysics");
			Class<?> genderRenderState = Class.forName("com.wildfire.client.render.GenderRenderState");
			Class<?> fabricClientHelper = Class.forName("com.wildfire.fabric.client.FabricClientHelper");
			Class<?> genderLayer = Class.forName("com.wildfire.client.render.GenderLayer");
			Class<?> genderArmorLayer = Class.forName("com.wildfire.client.render.GenderArmorLayer");

			stateDataKey = (RenderStateDataKey<Object>) fabricClientHelper.getField("STATE").get(null);
			if (stateDataKey == null) {
				throw new IllegalStateException("FabricClientHelper.STATE is null");
			}

			newMannequinHolder = lookup.findConstructor(mannequinHolder, MethodType.methodType(void.class, UUID.class));
			holderGender = lookup.findVirtual(holderBase, "gender", MethodType.methodType(configValue));
			holderBreasts = lookup.findVirtual(holderBase, "breasts", MethodType.methodType(breasts));
			holderBreastPhysics = lookup.findVirtual(holderBase, "breastPhysics", MethodType.methodType(bothPhysics));
			holderShowInArmor = lookup.findVirtual(avatarHolder, "showBreastsInArmor", MethodType.methodType(configValue));
			configValueUpdate = lookup.findVirtual(configValue, "update", MethodType.methodType(boolean.class, Object.class));

			breastsBustSize = lookup.findVirtual(breasts, "bustSize", MethodType.methodType(configValue));
			breastsXOffset = lookup.findVirtual(breasts, "xOffset", MethodType.methodType(configValue));
			breastsYOffset = lookup.findVirtual(breasts, "yOffset", MethodType.methodType(configValue));
			breastsZOffset = lookup.findVirtual(breasts, "zOffset", MethodType.methodType(configValue));
			breastsCleavage = lookup.findVirtual(breasts, "cleavage", MethodType.methodType(configValue));
			breastsPhysicsCfg = lookup.findVirtual(breasts, "physics", MethodType.methodType(breastsPhysicsCfgCls));

			physicsEnabled = lookup.findVirtual(breastsPhysicsCfgCls, "enabled", MethodType.methodType(configValue));
			physicsUniboob = lookup.findVirtual(breastsPhysicsCfgCls, "uniboob", MethodType.methodType(configValue));
			physicsBounce = lookup.findVirtual(breastsPhysicsCfgCls, "bounceMultiplier", MethodType.methodType(configValue));
			physicsFloppiness = lookup.findVirtual(breastsPhysicsCfgCls, "floppiness", MethodType.methodType(configValue));

			bothPhysicsTick = lookup.findVirtual(bothPhysics, "tick", MethodType.methodType(void.class, LivingEntity.class));
			newGenderRenderState = lookup.findConstructor(
					genderRenderState,
					MethodType.methodType(void.class, holderBase, LivingEntity.class, HumanoidRenderState.class, float.class));
			newGenderLayer = lookup.findConstructor(
					genderLayer,
					MethodType.methodType(void.class, RenderLayerParent.class));
			newGenderArmorLayer = lookup.findConstructor(
					genderArmorLayer,
					MethodType.methodType(void.class, RenderLayerParent.class, EquipmentLayerRenderer.class));

			config = FemaleGenderCompatConfig.load(FemaleGenderCompatConfig.defaultPath());
			configRevision++;
			WildfireGenderCompat.setBridgeActive(true);
			SoulMateMod.LOGGER.info(
					"SoulMate: Bound soft compatibility bridge to Female Gender Mod ({}).",
					WildfireGenderCompat.MOD_ID);
		} catch (Throwable t) {
			WildfireGenderCompat.setBridgeActive(false);
			SoulMateMod.LOGGER.warn(
					"SoulMate: Detected '{}' but could not bind runtime bridge ({}); falling back to built-in female layer.",
					WildfireGenderCompat.MOD_ID,
					t.toString());
		}
	}

	public static FemaleGenderCompatConfig config() {
		return config;
	}

	public static void updateConfig(FemaleGenderCompatConfig updated, boolean persist) {
		if (updated == null) {
			return;
		}
		config = updated;
		configRevision++;
		if (persist) {
			FemaleGenderCompatConfig.save(FemaleGenderCompatConfig.defaultPath(), updated);
		}
	}

	@SuppressWarnings("unchecked")
	public static RenderLayer<CompanionRenderState, CompanionModel> createGenderLayer(
			RenderLayerParent<CompanionRenderState, CompanionModel> parent) {
		if (!WildfireGenderCompat.isBridgeActive()) {
			return null;
		}
		try {
			return (RenderLayer<CompanionRenderState, CompanionModel>) newGenderLayer.invoke(parent);
		} catch (Throwable t) {
			logOnce("createGenderLayer", t);
			return null;
		}
	}

	@SuppressWarnings("unchecked")
	public static RenderLayer<CompanionRenderState, CompanionModel> createGenderArmorLayer(
			RenderLayerParent<CompanionRenderState, CompanionModel> parent,
			EquipmentLayerRenderer equipmentRenderer) {
		if (!WildfireGenderCompat.isBridgeActive() || equipmentRenderer == null) {
			return null;
		}
		try {
			return (RenderLayer<CompanionRenderState, CompanionModel>) newGenderArmorLayer.invoke(parent, equipmentRenderer);
		} catch (Throwable t) {
			logOnce("createGenderArmorLayer", t);
			return null;
		}
	}

	public static void prepareRenderState(CompanionEntity entity, CompanionRenderState state, float partialTick) {
		if (!WildfireGenderCompat.isBridgeActive()) {
			return;
		}
		try {
			if (!state.femaleModel) {
				state.setData(stateDataKey, null);
				HolderEntry existing = HOLDERS.get(entity.getUUID());
				if (existing != null && existing.lastFemale) {
					setValue(holderGender.invoke(existing.holder), genderMale);
					existing.lastFemale = false;
				}
				return;
			}

			HolderEntry entry = getOrCreateEntry(entity.getUUID());
			int rev = configRevision;
			if (!entry.lastFemale || entry.appliedRevision != rev) {
				applyConfig(entry.holder, config);
				entry.lastFemale = true;
				entry.appliedRevision = rev;
			}
			if (!entry.warmedUp) {
				// First tick captures prePos; second tick initializes breastSize so frame 1 is never blank.
				tickPhysics(entry.holder, entity);
				tickPhysics(entry.holder, entity);
				entry.warmedUp = true;
			}

			Object genderRenderState = newGenderRenderState.invoke(entry.holder, entity, state, partialTick);
			state.setData(stateDataKey, genderRenderState);
		} catch (Throwable t) {
			logOnce("prepareRenderState", t);
		}
	}

	public static void onClientTick(Minecraft client) {
		if (!WildfireGenderCompat.isBridgeActive() || HOLDERS.isEmpty() || client.level == null || client.isPaused()) {
			return;
		}
		int rev = configRevision;
		for (Map.Entry<UUID, HolderEntry> mapEntry : HOLDERS.entrySet()) {
			HolderEntry entry = mapEntry.getValue();
			if (!entry.lastFemale) {
				continue;
			}
			Entity entity = client.level.getEntity(mapEntry.getKey());
			if (!(entity instanceof CompanionEntity companion) || !companion.isAlive()) {
				continue;
			}
			try {
				if (entry.appliedRevision != rev) {
					applyConfig(entry.holder, config);
					entry.appliedRevision = rev;
				}
				tickPhysics(entry.holder, companion);
			} catch (Throwable t) {
				logOnce("onClientTick", t);
			}
		}
	}

	public static void onEntityUnload(Entity entity) {
		if (entity instanceof CompanionEntity) {
			HOLDERS.remove(entity.getUUID());
		}
	}

	public static void onClientDisconnect() {
		HOLDERS.clear();
	}

	private static HolderEntry getOrCreateEntry(UUID uuid) throws Throwable {
		HolderEntry existing = HOLDERS.get(uuid);
		if (existing != null) {
			return existing;
		}
		Object holder = newMannequinHolder.invoke(uuid);
		HolderEntry created = new HolderEntry(holder);
		HolderEntry raced = HOLDERS.putIfAbsent(uuid, created);
		return raced != null ? raced : created;
	}

	private static void applyConfig(Object holder, FemaleGenderCompatConfig cfg) throws Throwable {
		setValue(holderGender.invoke(holder), genderFemale);
		setValue(holderShowInArmor.invoke(holder), cfg.showInArmor());

		Object breasts = holderBreasts.invoke(holder);
		setValue(breastsBustSize.invoke(breasts), cfg.bustSize());
		setValue(breastsXOffset.invoke(breasts), cfg.xOffset());
		setValue(breastsYOffset.invoke(breasts), cfg.yOffset());
		setValue(breastsZOffset.invoke(breasts), cfg.zOffset());
		setValue(breastsCleavage.invoke(breasts), cfg.cleavage());

		Object physicsCfg = breastsPhysicsCfg.invoke(breasts);
		setValue(physicsEnabled.invoke(physicsCfg), cfg.physicsEnabled());
		setValue(physicsUniboob.invoke(physicsCfg), cfg.uniboob());
		setValue(physicsBounce.invoke(physicsCfg), cfg.bounceMultiplier());
		setValue(physicsFloppiness.invoke(physicsCfg), cfg.floppiness());
	}

	private static void setValue(Object configValue, Object value) throws Throwable {
		configValueUpdate.invoke(configValue, value);
	}

	private static void tickPhysics(Object holder, LivingEntity entity) throws Throwable {
		Object physics = holderBreastPhysics.invoke(holder);
		bothPhysicsTick.invoke(physics, entity);
	}

	private static void logOnce(String stage, Throwable t) {
		if (!loggedRuntimeError) {
			loggedRuntimeError = true;
			SoulMateMod.LOGGER.warn("SoulMate: Female Gender Mod bridge error in {}: {}", stage, t.toString());
		}
	}

	private static final class HolderEntry {
		final Object holder;
		boolean lastFemale;
		int appliedRevision;
		boolean warmedUp;

		HolderEntry(Object holder) {
			this.holder = holder;
		}
	}
}
