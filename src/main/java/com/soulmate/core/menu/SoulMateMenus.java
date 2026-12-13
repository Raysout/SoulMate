package com.soulmate.core.menu;

import com.soulmate.SoulMateMod;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;

public final class SoulMateMenus {
	public static MenuType<CompanionEquipmentMenu> COMPANION_EQUIPMENT;

	private SoulMateMenus() {
	}

	public static void register() {
		COMPANION_EQUIPMENT = Registry.register(
				BuiltInRegistries.MENU,
				SoulMateMod.id("companion_equipment"),
				new MenuType<>(CompanionEquipmentMenu::new, FeatureFlags.VANILLA_SET));
	}
}
