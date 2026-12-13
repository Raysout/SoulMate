package com.soulmate.core.component;

import com.soulmate.api.mind.ChestCategory;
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
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Locale;
import java.util.Optional;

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

	public static Optional<EquipmentSlot> armorSlotFor(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return Optional.empty();
		}
		Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
		if (equippable == null) {
			return Optional.empty();
		}
		EquipmentSlot slot = equippable.slot();
		return switch (slot) {
			case HEAD, CHEST, LEGS, FEET -> Optional.of(slot);
			default -> Optional.empty();
		};
	}

	public static float scoreArmor(ItemStack stack, EquipmentSlot slot) {
		if (stack == null || stack.isEmpty() || slot == null) {
			return 0.0f;
		}
		if (armorSlotFor(stack).map(s -> s != slot).orElse(true)) {
			return 0.0f;
		}
		ItemAttributeModifiers modifiers = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
		double armor = modifiers.compute(Attributes.ARMOR, 0.0, slot);
		double toughness = modifiers.compute(Attributes.ARMOR_TOUGHNESS, 0.0, slot);
		double enchantBonus = stack.isEnchanted() ? 1.5 : 0.0;
		return (float) Math.max(0.0, armor * 4.0 + toughness * 2.0 + enchantBonus);
	}

	public static boolean isEdible(ItemStack stack) {
		return stack != null && !stack.isEmpty()
				&& (stack.has(DataComponents.FOOD) || stack.is(SoulMateTags.COMPANION_EDIBLE));
	}

	/**
	 * Safe food for autonomous self-healing/hunger: excludes personal gifts, rare/valuable items
	 * (golden apples, chorus fruit), harmful foods (rotten flesh, spider eye, pufferfish, raw chicken),
	 * and anything listed in {@code #soulmate:companion_forbidden_food}.
	 */
	public static boolean isSafeSelfConsumeFood(ItemStack stack) {
		if (!isEdible(stack) || isPersonalGift(stack)) {
			return false;
		}
		if (stack.is(SoulMateTags.COMPANION_FORBIDDEN_FOOD)) {
			return false;
		}
		if (stack.is(Items.GOLDEN_APPLE)
				|| stack.is(Items.ENCHANTED_GOLDEN_APPLE)
				|| stack.is(Items.CHORUS_FRUIT)
				|| stack.is(Items.SUSPICIOUS_STEW)
				|| stack.is(Items.OMINOUS_BOTTLE)
				|| stack.is(Items.ROTTEN_FLESH)
				|| stack.is(Items.SPIDER_EYE)
				|| stack.is(Items.POISONOUS_POTATO)
				|| stack.is(Items.PUFFERFISH)
				|| stack.is(Items.CHICKEN)) {
			return false;
		}
		return true;
	}

	public static boolean isEquipmentOrTool(ItemStack stack) {
		return stack != null && !stack.isEmpty() && stack.isDamageableItem() && !isEdible(stack);
	}

	public static boolean isRangedWeapon(ItemStack stack) {
		return stack != null && !stack.isEmpty()
				&& (stack.getItem() instanceof BowItem || stack.getItem() instanceof CrossbowItem);
	}

	public static boolean isArrow(ItemStack stack) {
		return stack != null && !stack.isEmpty() && stack.is(ItemTags.ARROWS);
	}

	public static boolean isEssentialGear(ItemStack stack) {
		return stack != null && !stack.isEmpty()
				&& (isEquipmentOrTool(stack) || isRangedWeapon(stack) || isArrow(stack)
						|| stack.is(Items.SHIELD) || stack.is(Items.TORCH) || isPersonalGift(stack));
	}

	/**
	 * Treats custom-named items (heirlooms/gifts named on an anvil) or items tagged {@code soulmate_gift}
	 * as cherished personal gifts that must never be unloaded into base chests or discarded.
	 */
	public static boolean isPersonalGift(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return false;
		}
		if (stack.has(DataComponents.CUSTOM_NAME)) {
			return true;
		}
		CustomData custom = stack.get(DataComponents.CUSTOM_DATA);
		return custom != null && custom.copyTag().getBooleanOr("soulmate_gift", false);
	}

	public static void setPersonalGift(ItemStack stack, boolean gift) {
		if (stack == null || stack.isEmpty()) {
			return;
		}
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
			if (gift) {
				tag.putBoolean("soulmate_gift", true);
			} else {
				tag.remove("soulmate_gift");
			}
		});
	}

	/**
	 * Classifies an item stack into a coarse thematic {@link ChestCategory} for multi-chest base sorting
	 * and Mini-GOAP tool chest lookup.
	 */
	public static ChestCategory classifyChestCategory(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return ChestCategory.MISC;
		}
		if (isEquipmentOrTool(stack) || isRangedWeapon(stack) || isArrow(stack) || stack.is(Items.SHIELD)) {
			return ChestCategory.TOOLS;
		}
		if (isEdible(stack)) {
			return ChestCategory.FOOD;
		}
		if (stack.is(ItemTags.LOGS) || stack.is(ItemTags.PLANKS) || stack.is(ItemTags.SAPLINGS) || stack.is(Items.STICK)) {
			return ChestCategory.WOOD;
		}
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		if (path.contains("ore") || path.contains("ingot") || path.contains("nugget")
				|| path.startsWith("raw_") || path.equals("diamond") || path.equals("emerald")
				|| path.equals("coal") || path.equals("charcoal") || path.equals("redstone")
				|| path.equals("lapis_lazuli") || path.equals("quartz") || path.equals("amethyst_shard")
				|| path.equals("netherite_scrap")) {
			return ChestCategory.ORES;
		}
		if (stack.getItem() instanceof BlockItem) {
			return ChestCategory.BLOCKS;
		}
		return ChestCategory.MISC;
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
