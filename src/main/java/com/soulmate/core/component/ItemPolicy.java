package com.soulmate.core.component;

import com.soulmate.core.util.SoulMateTags;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Locale;

/**
 * Pure item classification, tool scoring, disposable scaffold block policy, and item-spec matching.
 */
public final class ItemPolicy {
	private ItemPolicy() {
	}

	public static float scoreTool(ItemStack stack, BlockState state) {
		if (stack == null || stack.isEmpty()) {
			return 1.0f;
		}
		float speed = stack.getDestroySpeed(state);
		boolean correct = stack.isCorrectToolForDrops(state);
		return (correct ? 100.0f : 0.0f) + speed;
	}

	/**
	 * Computes total main-hand melee attack damage for an item (base fist = 1.0, netherite sword = 8.0, etc.).
	 */
	public static float weaponAttackDamage(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return 1.0f;
		}
		ItemAttributeModifiers modifiers = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
		return (float) Math.max(1.0, modifiers.compute(Attributes.ATTACK_DAMAGE, 1.0, EquipmentSlot.MAINHAND));
	}

	public static boolean isEdible(ItemStack stack) {
		return stack != null && !stack.isEmpty()
				&& (stack.has(DataComponents.FOOD) || stack.is(SoulMateTags.COMPANION_EDIBLE));
	}

	public static boolean isEquipmentOrTool(ItemStack stack) {
		return stack != null && !stack.isEmpty() && stack.isDamageableItem() && !isEdible(stack);
	}

	public static boolean isDisposableBuildingBlock(ItemStack stack) {
		if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof BlockItem blockItem)) {
			return false;
		}
		Block block = blockItem.getBlock();
		if (block instanceof EntityBlock || block instanceof FallingBlock) {
			return false;
		}
		BlockState state = block.defaultBlockState();
		return state.is(Blocks.COBBLESTONE) || state.is(Blocks.DIRT) || state.is(Blocks.COBBLED_DEEPSLATE)
				|| state.is(Blocks.DEEPSLATE) || state.is(Blocks.STONE) || state.is(Blocks.NETHERRACK)
				|| state.is(Blocks.SANDSTONE) || state.is(Blocks.ANDESITE) || state.is(Blocks.DIORITE)
				|| state.is(Blocks.GRANITE) || state.is(Blocks.TUFF) || state.is(Blocks.COARSE_DIRT)
				|| state.is(Blocks.ROOTED_DIRT) || state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.PODZOL)
				|| state.is(Blocks.MUD) || state.is(Blocks.PACKED_MUD) || state.is(Blocks.BLACKSTONE)
				|| state.is(Blocks.BASALT) || state.is(Blocks.CALCITE) || state.is(Blocks.DRIPSTONE_BLOCK)
				|| state.is(Blocks.END_STONE) || state.is(Blocks.TERRACOTTA) || state.is(Blocks.SNOW_BLOCK)
				|| state.is(BlockTags.PLANKS);
	}

	public static boolean matchesItemSpec(ItemStack stack, String rawSpec) {
		if (stack == null || stack.isEmpty()) {
			return false;
		}
		String spec = rawSpec == null ? "" : rawSpec.trim().toLowerCase(Locale.ROOT);
		if (spec.isEmpty() || spec.equals("any") || spec.equals("*")) {
			return !isEquipmentOrTool(stack);
		}
		if (spec.equals("food") || spec.equals("edible")) {
			return isEdible(stack);
		}
		if (spec.equals("wood") || spec.equals("logs")) {
			return stack.is(ItemTags.LOGS);
		}
		if (spec.startsWith("#")) {
			Identifier tagId = Identifier.tryParse(spec.substring(1));
			if (tagId == null) {
				return false;
			}
			TagKey<Item> tagKey = TagKey.create(Registries.ITEM, tagId);
			return stack.is(tagKey);
		}
		Identifier itemKey = BuiltInRegistries.ITEM.getKey(stack.getItem());
		Identifier parsed = spec.indexOf(':') >= 0
				? Identifier.tryParse(spec)
				: Identifier.tryParse("minecraft:" + spec);
		if (parsed != null && itemKey.equals(parsed)) {
			return true;
		}
		return itemKey.getPath().contains(spec);
	}
}
