package com.soulmate.core.dialogue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.soulmate.SoulMateMod;
import com.soulmate.api.dialogue.DialogueTurn;
import com.soulmate.api.mind.MemoryModule;
import com.soulmate.api.mind.MemoryModuleType;
import com.soulmate.api.ui.CompanionUiDataProvider;
import com.soulmate.config.SoulMateConfig;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * Pluggable {@link MemoryModule} storing recent companion dialogue turns.
 * Survives save/load/respawn automatically and publishes a live UI section ({@code soulmate:chat})
 * for {@code ChatUiTab} via {@link CompanionUiDataProvider}.
 */
public final class DialogueHistoryMemory implements MemoryModule {
	public static final Identifier ID = SoulMateMod.id("dialogue_history");
	public static final Identifier UI_SECTION_ID = SoulMateMod.id("chat");
	public static final int MAX_TURNS = 20;

	public static final Codec<DialogueHistoryMemory> CODEC = Codec.STRING.xmap(
			encoded -> {
				DialogueHistoryMemory mem = new DialogueHistoryMemory();
				mem.decode(encoded);
				return mem;
			},
			DialogueHistoryMemory::encode);

	public static final MemoryModuleType<DialogueHistoryMemory> TYPE = MemoryModuleType.of(
			ID,
			DialogueHistoryMemory::new,
			CODEC);

	private final List<DialogueTurn> turns = new ArrayList<>();
	private String lastProviderId = "offline";
	private boolean dirty = false;

	public void append(String speaker, String text, String providerId) {
		if (text == null || text.isBlank()) {
			return;
		}
		turns.add(new DialogueTurn(speaker, text, System.currentTimeMillis()));
		while (turns.size() > MAX_TURNS) {
			turns.removeFirst();
		}
		if (providerId != null && !providerId.isBlank()) {
			lastProviderId = providerId;
		}
		dirty = true;
	}

	public List<DialogueTurn> recentTurns(int limit) {
		if (turns.isEmpty() || limit <= 0) {
			return List.of();
		}
		int from = Math.max(0, turns.size() - limit);
		return List.copyOf(turns.subList(from, turns.size()));
	}

	public String lastProviderId() {
		return lastProviderId;
	}

	public String encodeUiSectionJson() {
		JsonObject root = new JsonObject();
		root.addProperty("mode", SoulMateConfig.current().aiMode());
		root.addProperty("provider", lastProviderId);
		JsonArray arr = new JsonArray();
		for (DialogueTurn turn : turns) {
			JsonObject o = new JsonObject();
			o.addProperty("s", turn.isPlayer() ? "p" : "c");
			o.addProperty("t", turn.text());
			arr.add(o);
		}
		root.add("h", arr);
		return root.toString();
	}

	public static CompanionUiDataProvider uiDataProvider() {
		return new CompanionUiDataProvider(UI_SECTION_ID, view -> {
			if (view == null) {
				return "";
			}
			DialogueHistoryMemory history = view.mind().memories().get(TYPE);
			return history.encodeUiSectionJson();
		});
	}

	@Override
	public boolean consumeDirty() {
		boolean wasDirty = dirty;
		dirty = false;
		return wasDirty;
	}

	@Override
	public boolean isEmpty() {
		return turns.isEmpty();
	}

	public String encode() {
		JsonObject root = new JsonObject();
		root.addProperty("p", lastProviderId);
		JsonArray arr = new JsonArray();
		for (DialogueTurn turn : turns) {
			JsonObject o = new JsonObject();
			o.addProperty("s", turn.speaker());
			o.addProperty("t", turn.text());
			o.addProperty("ts", turn.timestampMs());
			arr.add(o);
		}
		root.add("h", arr);
		return root.toString();
	}

	public void decode(String encoded) {
		turns.clear();
		if (encoded == null || encoded.isBlank()) {
			return;
		}
		try {
			JsonElement parsed = JsonParser.parseString(encoded);
			if (parsed == null || !parsed.isJsonObject()) {
				return;
			}
			JsonObject root = parsed.getAsJsonObject();
			if (root.has("p") && root.get("p").isJsonPrimitive()) {
				lastProviderId = root.get("p").getAsString();
			}
			if (root.has("h") && root.get("h").isJsonArray()) {
				for (JsonElement el : root.getAsJsonArray("h")) {
					if (!el.isJsonObject()) {
						continue;
					}
					JsonObject o = el.getAsJsonObject();
					String s = o.has("s") ? o.get("s").getAsString() : DialogueTurn.SPEAKER_PLAYER;
					String t = o.has("t") ? o.get("t").getAsString() : "";
					long ts = o.has("ts") ? o.get("ts").getAsLong() : 0L;
					if (!t.isBlank()) {
						turns.add(new DialogueTurn(s, t, ts));
					}
				}
				while (turns.size() > MAX_TURNS) {
					turns.removeFirst();
				}
			}
		} catch (Exception ignored) {
			// Ignore malformed history gracefully
		}
		dirty = false;
	}

	@Override
	public String describeForDialogue() {
		return turns.isEmpty() ? "" : "chatTurns=" + turns.size();
	}
}
