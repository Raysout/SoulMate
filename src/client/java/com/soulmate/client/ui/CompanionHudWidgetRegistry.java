package com.soulmate.client.ui;

import com.soulmate.network.CompanionUiSnapshot;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class CompanionHudWidgetRegistry {
	public interface HudWidget {
		Identifier id();

		int order();

		void render(GuiGraphicsExtractor g, Font font, CompanionUiSnapshot snapshot, int screenW, int screenH);
	}

	private static final Map<Identifier, HudWidget> BY_ID = new LinkedHashMap<>();
	private static volatile List<HudWidget> SORTED = List.of();

	private CompanionHudWidgetRegistry() {
	}

	public static synchronized void register(HudWidget widget) {
		Objects.requireNonNull(widget, "widget");
		BY_ID.put(widget.id(), widget);
		List<HudWidget> list = new ArrayList<>(BY_ID.values());
		list.sort(Comparator.comparingInt(HudWidget::order));
		SORTED = List.copyOf(list);
	}

	public static List<HudWidget> all() {
		return SORTED;
	}
}
