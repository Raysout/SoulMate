package com.soulmate.client.ui;

import com.soulmate.api.mind.CompanionStance;
import com.soulmate.network.CompanionUiSnapshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.resources.Identifier;

import java.util.Map;
import java.util.function.Consumer;

public interface CompanionUiContext {
	CompanionUiSnapshot snapshot();

	Map<String, String> draftValues();

	void addWidget(AbstractWidget widget);

	void setStance(CompanionStance stance);

	void cancelOrder();

	void openInventory();

	void openCustomize();

	void gotoWaypoint(String waypointName);

	void issueTask(Identifier taskId, Map<String, String> params);

	void submitRequest(Identifier requestId, Map<String, String> params);

	void requestRebuild();

	void closeScreen();

	default void addWidgetIf(boolean condition, Consumer<CompanionUiContext> adder) {
		if (condition) {
			adder.accept(this);
		}
	}
}
