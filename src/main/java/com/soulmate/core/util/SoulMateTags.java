package com.soulmate.core.util;

import com.soulmate.SoulMateMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

public final class SoulMateTags {
	public static final TagKey<Item> COMPANION_EDIBLE =
			TagKey.create(Registries.ITEM, SoulMateMod.id("companion_edible"));

	private SoulMateTags() {
	}
}
