package com.soulmate.client.ui;

import com.soulmate.network.CompanionUiSnapshot;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

public final class CompanionRadialActionRegistry {
	public record RadialAction(
			Identifier id,
			int order,
			Function<CompanionUiSnapshot, Component> labelProvider,
			Supplier<ItemStack> iconSupplier,
			int accentColor,
			Consumer<CompanionUiSnapshot> onSelect) {

		public RadialAction {
			Objects.requireNonNull(id, "id");
			Objects.requireNonNull(labelProvider, "labelProvider");
			Objects.requireNonNull(iconSupplier, "iconSupplier");
			Objects.requireNonNull(onSelect, "onSelect");
		}
	}

	private static final Map<Identifier, RadialAction> BY_ID = new LinkedHashMap<>();
	private static volatile List<RadialAction> SORTED = List.of();

	private CompanionRadialActionRegistry() {
	}

	public static synchronized void register(RadialAction action) {
		Objects.requireNonNull(action, "action");
		BY_ID.put(action.id(), action);
		List<RadialAction> list = new ArrayList<>(BY_ID.values());
		list.sort(Comparator.comparingInt(RadialAction::order));
		SORTED = List.copyOf(list);
	}

	public static List<RadialAction> all() {
		return SORTED;
	}
}
