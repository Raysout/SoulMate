package com.soulmate.core.skill;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.soulmate.SoulMateMod;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.skill.SkillEffectSpec;
import com.soulmate.api.skill.SkillNodeDefinition;
import com.soulmate.api.skill.SkillXpSource;
import com.soulmate.api.ui.CompanionUiDataProvider;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.state.WorldCompanionManager;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

/**
 * Central XP award bus (companion + nearby co-op owner actions) and Stage 6 UI data provider for {@code soulmate:skills}.
 */
public final class SkillEventBus {
	public static final Identifier UI_SECTION_ID = SoulMateMod.id("skills");
	private static final double COOP_XP_RADIUS_SQ = 24.0 * 24.0;
	private static final Gson COMPACT_GSON = new GsonBuilder().disableHtmlEscaping().create();

	private SkillEventBus() {
	}

	public static void awardXp(CompanionEntity companion, SkillXpSource source) {
		if (companion == null || source == null || companion.isDeadOrDying()) {
			return;
		}
		awardXp(companion, source.defaultXp());
	}

	public static void awardXp(CompanionEntity companion, int amount) {
		if (companion == null || amount <= 0 || companion.isDeadOrDying()) {
			return;
		}
		SkillComponent skills = companion.skills();
		int gainedLevels = skills.addXp(amount);
		if (gainedLevels > 0) {
			companion.asView().social().playVoice(VoiceEvent.TASK_DONE);
			companion.asView().social().notifyOwnerLocalized(
					"message.soulmate.skill.level_up",
					Integer.toString(skills.level()),
					Integer.toString(skills.availablePoints()));
		}
	}

	public static void onOwnerCoopAction(ServerPlayer owner, SkillXpSource source) {
		if (owner == null || source == null || owner.level().getServer() == null) {
			return;
		}
		WorldCompanionManager.get(owner.level().getServer())
				.findLoadedCompanion(owner.level().getServer(), owner.getUUID())
				.ifPresent(companion -> {
					if (companion.level() == owner.level()
							&& companion.distanceToSqr(owner) <= COOP_XP_RADIUS_SQ) {
						awardXp(companion, source);
					}
				});
	}

	/**
	 * Registers into {@code CompanionDataSectionRegistry} (Stage 6) so {@code SkillsUiTab} receives live
	 * level, XP, points, unlocked IDs, and all data-driven skill nodes without touching {@code CompanionMenuScreen}.
	 */
	public static CompanionUiDataProvider uiDataProvider() {
		return new CompanionUiDataProvider(UI_SECTION_ID, view -> {
			SkillComponent skills = view.mind().memories().get(SkillComponent.TYPE);
			List<SkillNodeDefinition> allNodes = SoulMateRegistriesImpl.instance().skills().allSorted();
			return encodeUiSectionJson(skills, allNodes);
		});
	}

	public static String encodeUiSectionJson(SkillComponent skills, List<SkillNodeDefinition> allNodes) {
		JsonObject root = new JsonObject();
		root.addProperty("lvl", skills.level());
		root.addProperty("xp", skills.xp());
		root.addProperty("next", skills.xpForNextLevel());
		root.addProperty("pts", skills.availablePoints());

		JsonArray unlocked = new JsonArray();
		for (Identifier id : skills.unlockedSkills()) {
			unlocked.add(id.toString());
		}
		root.add("u", unlocked);

		JsonArray nodes = new JsonArray();
		for (SkillNodeDefinition n : allNodes) {
			JsonObject no = new JsonObject();
			no.addProperty("id", n.id().toString());
			no.addProperty("b", n.branch().toString());
			no.addProperty("t", n.tier());
			no.addProperty("c", n.cost());
			no.addProperty("i", n.iconItem());
			if (!n.prerequisites().isEmpty()) {
				JsonArray p = new JsonArray();
				for (Identifier pre : n.prerequisites()) {
					p.add(pre.toString());
				}
				no.add("p", p);
			}
			if (!n.effects().isEmpty()) {
				JsonArray eff = new JsonArray();
				for (SkillEffectSpec spec : n.effects()) {
					JsonObject eo = new JsonObject();
					eo.addProperty("k", spec.effectTypeId().getPath());
					eo.addProperty("v", spec.amount());
					eff.add(eo);
				}
				no.add("e", eff);
			}
			nodes.add(no);
		}
		root.add("n", nodes);
		return COMPACT_GSON.toJson(root);
	}
}
