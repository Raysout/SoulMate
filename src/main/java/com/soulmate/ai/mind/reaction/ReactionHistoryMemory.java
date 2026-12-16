package com.soulmate.ai.mind.reaction;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.soulmate.SoulMateMod;
import com.soulmate.api.mind.MemoryModule;
import com.soulmate.api.mind.MemoryModuleType;
import com.soulmate.api.mind.reaction.TriggeredReaction;
import com.soulmate.api.ui.CompanionUiDataProvider;
import net.minecraft.resources.Identifier;

/**
 * Ephemeral session memory module holding the companion's {@link ReactionArbiter}
 * (3-tier cooldowns, quiet mode toggle, and 12-item recent reactions ring buffer)
 * and exposing the {@code soulmate:recent_reactions} UI section.
 */
public final class ReactionHistoryMemory implements MemoryModule {
	public static final Identifier ID = SoulMateMod.id("reaction_history");
	public static final Identifier UI_SECTION_ID = SoulMateMod.id("recent_reactions");

	public static final MemoryModuleType<ReactionHistoryMemory> TYPE =
			MemoryModuleType.ephemeral(ID, ReactionHistoryMemory::new);

	private final ReactionArbiter arbiter = new ReactionArbiter();

	public ReactionArbiter arbiter() {
		return arbiter;
	}

	public String encodeUiSectionJson() {
		JsonObject root = new JsonObject();
		root.addProperty("quiet", arbiter.isQuietMode());
		JsonArray items = new JsonArray();
		for (TriggeredReaction tr : arbiter.recentReactions()) {
			JsonObject o = new JsonObject();
			o.addProperty("id", tr.ruleId().toString());
			o.addProperty("dom", tr.domain().serializedName());
			o.addProperty("cat", tr.category());
			o.addProperty("key", tr.thoughtKey());
			o.addProperty("t", tr.gameTime());
			items.add(o);
		}
		root.add("items", items);
		return root.toString();
	}

	public static CompanionUiDataProvider uiDataProvider() {
		return new CompanionUiDataProvider(UI_SECTION_ID, view -> {
			if (view == null) {
				return "";
			}
			return view.mind().memories().get(TYPE).encodeUiSectionJson();
		});
	}

	@Override
	public boolean consumeDirty() {
		return false;
	}

	@Override
	public boolean isEmpty() {
		return arbiter.recentReactions().isEmpty();
	}

	@Override
	public String describeForDialogue() {
		var list = arbiter.recentReactions();
		if (list.isEmpty()) {
			return "";
		}
		return "Last reaction: " + list.get(0).ruleId().getPath();
	}
}
