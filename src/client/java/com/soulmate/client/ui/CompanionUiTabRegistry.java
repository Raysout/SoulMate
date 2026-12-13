package com.soulmate.client.ui;

import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public final class CompanionUiTabRegistry {
	private static final Map<Identifier, CompanionUiTab> BY_ID = new LinkedHashMap<>();
	private static volatile List<CompanionUiTab> SORTED = List.of();

	private CompanionUiTabRegistry() {
	}

	public static synchronized void register(CompanionUiTab tab) {
		Objects.requireNonNull(tab, "tab");
		BY_ID.put(tab.id(), tab);
		List<CompanionUiTab> list = new ArrayList<>(BY_ID.values());
		list.sort(Comparator.comparingInt(CompanionUiTab::order));
		SORTED = List.copyOf(list);
	}

	public static Optional<CompanionUiTab> get(Identifier id) {
		return Optional.ofNullable(BY_ID.get(id));
	}

	public static List<CompanionUiTab> all() {
		return SORTED;
	}
}
