package com.soulmate.core.util;

import com.soulmate.SoulMateMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

/**
 * Built-in item &amp; block tags for SoulMate (data-pack overridable).
 */
public final class SoulMateTags {
	public static final TagKey<Item> COMPANION_EDIBLE =
			TagKey.create(Registries.ITEM, SoulMateMod.id("companion_edible"));
	public static final TagKey<Item> COMPANION_FORBIDDEN_FOOD =
			TagKey.create(Registries.ITEM, SoulMateMod.id("companion_forbidden_food"));
	public static final TagKey<Block> PATH_BREAKABLE =
			TagKey.create(Registries.BLOCK, SoulMateMod.id("path_breakable"));
	public static final TagKey<Block> MINE_DENYLIST =
			TagKey.create(Registries.BLOCK, SoulMateMod.id("mine_denylist"));

	private SoulMateTags() {
	}
}
