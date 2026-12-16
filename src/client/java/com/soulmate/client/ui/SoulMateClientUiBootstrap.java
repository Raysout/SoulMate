package com.soulmate.client.ui;

import com.soulmate.SoulMateMod;
import com.soulmate.api.interaction.CompanionInteractionDefinition;
import com.soulmate.api.mind.CompanionStance;
import com.soulmate.client.screen.CompanionQuickParamScreen;
import com.soulmate.client.ui.tabs.AppearanceUiTab;
import com.soulmate.client.ui.tabs.ChatUiTab;
import com.soulmate.client.ui.tabs.JournalUiTab;
import com.soulmate.client.ui.tabs.OverviewUiTab;
import com.soulmate.client.ui.tabs.PsycheUiTab;
import com.soulmate.feature.requests.AskForHelpRequest;
import com.soulmate.feature.requests.AskForItemRequest;
import com.soulmate.feature.tasks.ChopWoodTask;
import com.soulmate.feature.tasks.FindFoodTask;
import com.soulmate.feature.tasks.MineBlocksTask;
import com.soulmate.network.CancelTaskC2SPayload;
import com.soulmate.network.IssueTaskC2SPayload;
import com.soulmate.network.SetStanceC2SPayload;
import com.soulmate.network.SoulMateNetworking;
import com.soulmate.network.SubmitRequestC2SPayload;
import com.soulmate.network.TriggerInteractionC2SPayload;
import com.soulmate.network.WaypointGotoC2SPayload;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Map;

/**
 * Registers SoulMate's built-in client UI tabs, Radial Wheel sectors, and HUD widget through the
 * exact same public client registries that future stages and addons use (dogfooding).
 */
public final class SoulMateClientUiBootstrap {
	private static boolean initialized = false;

	private SoulMateClientUiBootstrap() {
	}

	public static synchronized void registerDefaults() {
		if (initialized) {
			return;
		}
		initialized = true;

		// Core Main Menu Tabs (Stage 18: Skills moved to dedicated full-screen [J] Skill Tree)
		CompanionUiTabRegistry.register(new OverviewUiTab());
		CompanionUiTabRegistry.register(new PsycheUiTab());
		CompanionUiTabRegistry.register(new JournalUiTab());
		CompanionUiTabRegistry.register(new ChatUiTab());
		CompanionUiTabRegistry.register(new AppearanceUiTab());

		// Compact HUD Status Card + Stage 13 Learning Moment Gold Toast + Stage 17 Tactile Aim Arc
		CompanionHudWidgetRegistry.register(CompanionHudOverlay.createCompactStatusCard());
		CompanionHudWidgetRegistry.register(new LearningToastHudWidget());
		CompanionHudWidgetRegistry.register(new TactileAimHudWidget());

		// 8 Core Radial Orders & Requests Wheel Sectors
		CompanionRadialActionRegistry.register(new CompanionRadialActionRegistry.RadialAction(
				SoulMateMod.id("radial_chop_wood"), 10,
				s -> Component.translatable("task.soulmate.chop_wood.name"),
				() -> new ItemStack(Items.IRON_AXE), SoulMateTheme.GOLD,
				s -> sendTask(ChopWoodTask.ID, Map.of("count", "8"))));

		CompanionRadialActionRegistry.register(new CompanionRadialActionRegistry.RadialAction(
				SoulMateMod.id("radial_mine_blocks"), 20,
				s -> Component.translatable("task.soulmate.mine_blocks.name"),
				() -> new ItemStack(Items.IRON_PICKAXE), SoulMateTheme.GOLD,
				s -> SoulMateRegistriesImpl.instance().tasks().get(MineBlocksTask.ID).ifPresent(def ->
						Minecraft.getInstance().gui.setScreen(new CompanionQuickParamScreen(
								Component.translatable("task.soulmate.mine_blocks.name"),
								def.parameters(),
								params -> sendTask(MineBlocksTask.ID, params))))));

		CompanionRadialActionRegistry.register(new CompanionRadialActionRegistry.RadialAction(
				SoulMateMod.id("radial_find_food"), 30,
				s -> Component.translatable("task.soulmate.find_food.name"),
				() -> new ItemStack(Items.COOKED_BEEF), SoulMateTheme.GOLD,
				s -> sendTask(FindFoodTask.ID, Map.of("count", "4"))));

		CompanionRadialActionRegistry.register(new CompanionRadialActionRegistry.RadialAction(
				SoulMateMod.id("radial_ask_item"), 40,
				s -> Component.translatable("request.soulmate.ask_for_item.name"),
				() -> new ItemStack(Items.BREAD), SoulMateTheme.ACCENT_CYAN,
				s -> SoulMateRegistriesImpl.instance().requests().get(AskForItemRequest.ID).ifPresent(handler ->
						Minecraft.getInstance().gui.setScreen(new CompanionQuickParamScreen(
								Component.translatable("request.soulmate.ask_for_item.name"),
								handler.parameters(),
								params -> sendRequest(AskForItemRequest.ID, params))))));

		CompanionRadialActionRegistry.register(new CompanionRadialActionRegistry.RadialAction(
				SoulMateMod.id("radial_ask_help"), 50,
				s -> Component.translatable("request.soulmate.ask_for_help.name"),
				() -> new ItemStack(Items.SHIELD), SoulMateTheme.ACCENT_GREEN,
				s -> sendRequest(AskForHelpRequest.ID, Map.of())));

		CompanionRadialActionRegistry.register(new CompanionRadialActionRegistry.RadialAction(
				SoulMateMod.id("radial_cancel"), 60,
				s -> Component.translatable("screen.soulmate.menu.cancel"),
				() -> new ItemStack(Items.BARRIER), SoulMateTheme.ACCENT_RED,
				s -> {
					if (ClientPlayNetworking.canSend(CancelTaskC2SPayload.TYPE)) {
						ClientPlayNetworking.send(new CancelTaskC2SPayload(SoulMateNetworking.PROTOCOL_VERSION));
					}
				}));

		CompanionRadialActionRegistry.register(new CompanionRadialActionRegistry.RadialAction(
				SoulMateMod.id("radial_stance"), 70,
				s -> Component.translatable("screen.soulmate.radial.cycle_stance"),
				() -> new ItemStack(Items.COMPASS), SoulMateTheme.ACCENT_CYAN,
				s -> {
					CompanionStance next = CompanionStance.fromName(s.stanceName()).next();
					if (ClientPlayNetworking.canSend(SetStanceC2SPayload.TYPE)) {
						ClientPlayNetworking.send(new SetStanceC2SPayload(
								SoulMateNetworking.PROTOCOL_VERSION, next.serializedName()));
					}
				}));

		CompanionRadialActionRegistry.register(new CompanionRadialActionRegistry.RadialAction(
				SoulMateMod.id("radial_waypoint"), 80,
				s -> Component.translatable("screen.soulmate.radial.goto_home"),
				() -> new ItemStack(Items.LANTERN), SoulMateTheme.GOLD,
				s -> {
					String target = "home";
					if (!s.waypoints().isEmpty()) {
						String first = s.waypoints().getFirst();
						int sep = first.indexOf('|');
						target = sep > 0 ? first.substring(0, sep) : first;
					}
					if (ClientPlayNetworking.canSend(WaypointGotoC2SPayload.TYPE)) {
						ClientPlayNetworking.send(new WaypointGotoC2SPayload(
								SoulMateNetworking.PROTOCOL_VERSION, target));
					}
				}));

		// Stage 18: 8 Social Mini-Cutscene Actions in RadialCategory.ACTIONS ("Действия")
		registerRadialCutscene("radial_act_hug", 10, CompanionInteractionDefinition.HUG, Items.POPPY, 0xFFE88FB4);
		registerRadialCutscene("radial_act_high_five", 20, CompanionInteractionDefinition.HIGH_FIVE, Items.BLAZE_POWDER, SoulMateTheme.GOLD_BRIGHT);
		registerRadialCutscene("radial_act_give_gift", 30, CompanionInteractionDefinition.GIVE_GIFT, Items.ROSE_BUSH, SoulMateTheme.ACCENT_GREEN);
		registerRadialCutscene("radial_act_dance", 40, CompanionInteractionDefinition.DANCE_TOGETHER, Items.MUSIC_DISC_CAT, SoulMateTheme.ACCENT_CYAN);
		registerRadialCutscene("radial_act_campfire", 50, CompanionInteractionDefinition.SIT_BY_CAMPFIRE, Items.CAMPFIRE, SoulMateTheme.GOLD);
		registerRadialCutscene("radial_act_meal", 60, CompanionInteractionDefinition.SHARE_MEAL, Items.COOKED_BEEF, SoulMateTheme.ACCENT_GREEN);
		registerRadialCutscene("radial_act_cheer", 70, CompanionInteractionDefinition.CHEER_UP, Items.SUNFLOWER, SoulMateTheme.GOLD_BRIGHT);
		registerRadialCutscene("radial_act_apologize", 80, CompanionInteractionDefinition.APOLOGIZE, Items.WHITE_TULIP, SoulMateTheme.ACCENT_CYAN);
	}

	private static void registerRadialCutscene(
			String radialName,
			int order,
			net.minecraft.resources.Identifier interactionId,
			net.minecraft.world.item.Item icon,
			int color) {
		CompanionRadialActionRegistry.register(new CompanionRadialActionRegistry.RadialAction(
				SoulMateMod.id(radialName),
				order,
				CompanionRadialActionRegistry.RadialCategory.ACTIONS,
				s -> Component.translatable("interaction." + interactionId.getNamespace() + "." + interactionId.getPath() + ".name"),
				() -> new ItemStack(icon),
				color,
				s -> {
					if (ClientPlayNetworking.canSend(TriggerInteractionC2SPayload.TYPE)) {
						ClientPlayNetworking.send(new TriggerInteractionC2SPayload(
								SoulMateNetworking.PROTOCOL_VERSION, interactionId));
					}
				}));
	}

	private static void sendTask(net.minecraft.resources.Identifier id, Map<String, String> params) {
		if (ClientPlayNetworking.canSend(IssueTaskC2SPayload.TYPE)) {
			ClientPlayNetworking.send(new IssueTaskC2SPayload(SoulMateNetworking.PROTOCOL_VERSION, id, params));
		}
	}

	private static void sendRequest(net.minecraft.resources.Identifier id, Map<String, String> params) {
		if (ClientPlayNetworking.canSend(SubmitRequestC2SPayload.TYPE)) {
			ClientPlayNetworking.send(new SubmitRequestC2SPayload(SoulMateNetworking.PROTOCOL_VERSION, id, params));
		}
	}
}
