package com.soulmate.ai.mind.emotion;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.soulmate.SoulMateMod;
import com.soulmate.api.mind.MemoryEvent;
import com.soulmate.api.mind.MemoryModule;
import com.soulmate.api.mind.MemoryModuleType;
import com.soulmate.api.mind.emotion.CharacterAxes;
import com.soulmate.api.mind.emotion.DialogueTone;
import com.soulmate.api.mind.emotion.EmotionSnapshot;
import com.soulmate.api.mind.emotion.EmotionType;
import com.soulmate.api.mind.emotion.OrderRefusalReason;
import com.soulmate.api.ui.CompanionUiDataProvider;
import com.soulmate.config.SoulMateConfig;
import net.minecraft.resources.Identifier;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Memory v4 pluggable module storing the 12 continuous {@link EmotionType} channels,
 * 4 persistent {@link CharacterAxes}, burnout accumulator, and recent emotional triggers.
 * Publishes live UI data to {@code PsycheUiTab} via {@code soulmate:emotions}.
 */
public final class EmotionPersonalityMemory implements MemoryModule {
	public static final Identifier ID = SoulMateMod.id("emotion_personality");
	public static final Identifier UI_SECTION_ID = SoulMateMod.id("emotions");
	private static final int MAX_RECENT_TRIGGERS = 4;

	public static final Codec<EmotionPersonalityMemory> CODEC = Codec.STRING.xmap(
			encoded -> {
				EmotionPersonalityMemory mem = new EmotionPersonalityMemory();
				mem.decode(encoded);
				return mem;
			},
			EmotionPersonalityMemory::encode);

	public static final MemoryModuleType<EmotionPersonalityMemory> TYPE = MemoryModuleType.reactive(
			ID,
			EmotionPersonalityMemory::new,
			CODEC);

	private final EnumMap<EmotionType, Float> levels = new EnumMap<>(EmotionType.class);
	private CharacterAxes axes = CharacterAxes.BALANCED;
	private float burnout = 0.0f;
	private final Deque<String> recentTriggers = new ArrayDeque<>();
	private boolean dirty = false;

	public EmotionPersonalityMemory() {
		for (EmotionType t : EmotionType.values()) {
			levels.put(t, 0.0f);
		}
		levels.put(EmotionType.JOY, 0.35f);
		levels.put(EmotionType.CURIOSITY, 0.25f);
		levels.put(EmotionType.AFFECTION, 0.20f);
	}

	public float get(EmotionType type) {
		return levels.getOrDefault(type, 0.0f);
	}

	public CharacterAxes axes() {
		return axes;
	}

	public void setAxes(CharacterAxes next) {
		if (next != null && !next.equals(this.axes)) {
			this.axes = next;
			this.dirty = true;
		}
	}

	public void driftAxes(float dKind, float dCourage, float dSocial, float dDiligence) {
		float scale = (float) SoulMateConfig.current().personalityAndEmotions().personalityDriftRate();
		if (scale <= 0.0001f) {
			return;
		}
		setAxes(axes.drift(dKind * scale, dCourage * scale, dSocial * scale, dDiligence * scale));
	}

	public float burnout() {
		return burnout;
	}

	public void applyDelta(EmotionType type, float rawDelta, String triggerKey) {
		if (type == null || Math.abs(rawDelta) < 0.0001f) {
			return;
		}
		if (!SoulMateConfig.current().personalityAndEmotions().emotionsEnabled()) {
			return;
		}
		float scaled = rawDelta * axisSensitivity(type, rawDelta);
		float prev = levels.getOrDefault(type, 0.0f);
		float next = clamp01(prev + scaled);
		if (next != prev) {
			levels.put(type, next);
			dirty = true;
		}
		// Cross-inhibition: positive warmth suppresses negative states and vice versa
		if (scaled > 0.0f) {
			if (type == EmotionType.JOY || type == EmotionType.AFFECTION) {
				nudge(EmotionType.SADNESS, -scaled * 0.35f);
				nudge(EmotionType.LONELINESS, -scaled * 0.40f);
				nudge(EmotionType.DEPRESSION, -scaled * 0.25f);
			} else if (type == EmotionType.OFFENDED || type == EmotionType.ANGER) {
				nudge(EmotionType.JOY, -scaled * 0.45f);
				nudge(EmotionType.PLAYFULNESS, -scaled * 0.50f);
			} else if (type == EmotionType.GRATITUDE) {
				nudge(EmotionType.OFFENDED, -scaled * 0.45f);
				nudge(EmotionType.ANGER, -scaled * 0.30f);
			}
		}
		if (triggerKey != null && !triggerKey.isBlank()) {
			recentTriggers.remove(triggerKey);
			recentTriggers.addFirst(triggerKey);
			while (recentTriggers.size() > MAX_RECENT_TRIGGERS) {
				recentTriggers.removeLast();
			}
			dirty = true;
		}
	}

	public void addBurnout(float delta) {
		if (!SoulMateConfig.current().personalityAndEmotions().burnoutDepressionEnabled()) {
			return;
		}
		float factor = 1.0f - (axes.diligence() * 0.35f); // diligent companions resist burnout longer
		float next = clamp01(burnout + (delta > 0 ? delta * factor : delta));
		if (next != burnout) {
			burnout = next;
			dirty = true;
		}
		if (burnout >= 0.70f) {
			nudge(EmotionType.DEPRESSION, 0.08f);
		}
	}

	/**
	 * Periodic decay & emotional coupling invoked every 40 ticks by {@code EmotionDecayMechanic}.
	 */
	public void tickDecay(float dtFactor, boolean atHome, boolean ownerNearby, boolean idle) {
		if (!SoulMateConfig.current().personalityAndEmotions().emotionsEnabled()) {
			return;
		}
		float decayMult = (float) SoulMateConfig.current().personalityAndEmotions().emotionDecayMultiplier() * dtFactor;
		for (EmotionType t : EmotionType.values()) {
			float cur = levels.getOrDefault(t, 0.0f);
			float baseline = baselineFor(t);
			float rate = t == EmotionType.DEPRESSION ? 0.008f : 0.018f;
			float diff = baseline - cur;
			if (Math.abs(diff) > 0.002f) {
				float step = Math.signum(diff) * Math.min(Math.abs(diff), rate * decayMult);
				levels.put(t, clamp01(cur + step));
				dirty = true;
			}
		}

		// Loneliness when owner is away; recovery when owner is nearby or at home
		if (!ownerNearby) {
			nudge(EmotionType.LONELINESS, 0.012f * dtFactor);
			if (get(EmotionType.LONELINESS) >= 0.65f) {
				nudge(EmotionType.SADNESS, 0.010f * dtFactor);
			}
		} else {
			nudge(EmotionType.LONELINESS, -0.030f * dtFactor);
		}

		// Burnout & depression recovery while resting at home or idle
		if (atHome || idle) {
			addBurnout(-0.025f * dtFactor * (atHome ? 1.8f : 1.0f));
			if (atHome) {
				nudge(EmotionType.DEPRESSION, -0.022f * dtFactor);
				nudge(EmotionType.ANXIETY, -0.025f * dtFactor);
			}
		}

		// Prolonged sadness feeds depression when burnout/depression is enabled
		if (SoulMateConfig.current().personalityAndEmotions().burnoutDepressionEnabled()
				&& get(EmotionType.SADNESS) >= 0.65f && burnout >= 0.45f) {
			nudge(EmotionType.DEPRESSION, 0.015f * dtFactor);
		}
	}

	public OrderRefusalReason evaluateOrderRefusal(boolean isEmergency) {
		var cfg = SoulMateConfig.current().personalityAndEmotions();
		if (isEmergency || !cfg.emotionsEnabled() || !cfg.allowEmotionalOrderRefusals()) {
			return OrderRefusalReason.NONE;
		}
		if (get(EmotionType.OFFENDED) >= 0.65f) {
			return OrderRefusalReason.OFFENDED;
		}
		if (get(EmotionType.ANGER) >= 0.70f) {
			return OrderRefusalReason.ANGRY;
		}
		if (cfg.burnoutDepressionEnabled() && get(EmotionType.DEPRESSION) >= 0.70f) {
			return OrderRefusalReason.BURNOUT_DEPRESSION;
		}
		return OrderRefusalReason.NONE;
	}

	public EmotionType dominantEmotion() {
		EmotionType best = EmotionType.JOY;
		float bestVal = -1.0f;
		for (EmotionType t : EmotionType.values()) {
			float v = levels.getOrDefault(t, 0.0f);
			if (v > bestVal) {
				bestVal = v;
				best = t;
			}
		}
		return best;
	}

	public DialogueTone dialogueTone() {
		return axes.resolveTone();
	}

	public EmotionSnapshot snapshot() {
		return new EmotionSnapshot(
				levels,
				dominantEmotion(),
				axes,
				dialogueTone(),
				burnout,
				evaluateOrderRefusal(false),
				List.copyOf(recentTriggers));
	}

	@Override
	public void onMemoryEvent(MemoryEvent event) {
		if (event == null) {
			return;
		}
		switch (event.type()) {
			case TASK_COMPLETED -> {
				applyDelta(EmotionType.JOY, 0.10f, "task_done");
				applyDelta(EmotionType.PRIDE, 0.08f, null);
				addBurnout(0.10f);
			}
			case TASK_FAILED -> {
				applyDelta(EmotionType.SADNESS, 0.08f, "task_failed");
				addBurnout(0.06f);
			}
			case PROTECTED_OWNER -> {
				applyDelta(EmotionType.PRIDE, 0.14f, "protected_owner");
				applyDelta(EmotionType.AFFECTION, 0.06f, null);
				driftAxes(0.005f, 0.01f, 0f, 0f);
			}
			case GREETED_OWNER, CARED_FOR_OWNER -> {
				applyDelta(EmotionType.JOY, 0.08f, "owner_care");
				applyDelta(EmotionType.AFFECTION, 0.06f, null);
			}
			case OWNER_HURT, COMPANION_HURT -> applyDelta(EmotionType.ANXIETY, 0.22f, "hurt_danger");
			default -> {
			}
		}
	}

	public String encodeUiSectionJson() {
		JsonObject root = new JsonObject();
		EmotionType dom = dominantEmotion();
		root.addProperty("dom", dom.key());
		root.addProperty("domRgb", dom.accentRgb());
		root.addProperty("tone", dialogueTone().key());
		root.addProperty("burn", Math.round(burnout * 100));
		root.addProperty("ref", evaluateOrderRefusal(false).name());

		JsonObject ax = new JsonObject();
		ax.addProperty("k", round2(axes.kindness()));
		ax.addProperty("c", round2(axes.courage()));
		ax.addProperty("s", round2(axes.sociability()));
		ax.addProperty("d", round2(axes.diligence()));
		root.add("ax", ax);

		JsonObject em = new JsonObject();
		for (EmotionType t : EmotionType.values()) {
			em.addProperty(t.key(), Math.round(get(t) * 100));
		}
		root.add("em", em);

		JsonArray tr = new JsonArray();
		for (String t : recentTriggers) {
			tr.add(t);
		}
		root.add("tr", tr);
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

	public String encode() {
		JsonObject root = new JsonObject();
		root.addProperty("v", 1);
		root.addProperty("burn", burnout);
		root.addProperty("ak", axes.kindness());
		root.addProperty("ac", axes.courage());
		root.addProperty("as", axes.sociability());
		root.addProperty("ad", axes.diligence());
		JsonObject em = new JsonObject();
		for (EmotionType t : EmotionType.values()) {
			em.addProperty(t.key(), get(t));
		}
		root.add("em", em);
		JsonArray tr = new JsonArray();
		for (String t : recentTriggers) {
			tr.add(t);
		}
		root.add("tr", tr);
		return root.toString();
	}

	public void decode(String encoded) {
		if (encoded == null || encoded.isBlank()) {
			return;
		}
		try {
			JsonElement parsed = JsonParser.parseString(encoded);
			if (parsed == null || !parsed.isJsonObject()) {
				return;
			}
			JsonObject root = parsed.getAsJsonObject();
			burnout = root.has("burn") ? clamp01(root.get("burn").getAsFloat()) : 0.0f;
			axes = new CharacterAxes(
					root.has("ak") ? root.get("ak").getAsFloat() : CharacterAxes.BALANCED.kindness(),
					root.has("ac") ? root.get("ac").getAsFloat() : CharacterAxes.BALANCED.courage(),
					root.has("as") ? root.get("as").getAsFloat() : CharacterAxes.BALANCED.sociability(),
					root.has("ad") ? root.get("ad").getAsFloat() : CharacterAxes.BALANCED.diligence());
			if (root.has("em") && root.get("em").isJsonObject()) {
				JsonObject em = root.getAsJsonObject("em");
				for (EmotionType t : EmotionType.values()) {
					if (em.has(t.key())) {
						levels.put(t, clamp01(em.get(t.key()).getAsFloat()));
					}
				}
			}
			recentTriggers.clear();
			if (root.has("tr") && root.get("tr").isJsonArray()) {
				for (JsonElement el : root.getAsJsonArray("tr")) {
					if (el.isJsonPrimitive()) {
						recentTriggers.addLast(el.getAsString());
					}
				}
			}
		} catch (Exception ignored) {
		}
		dirty = false;
	}

	@Override
	public boolean consumeDirty() {
		boolean was = dirty;
		dirty = false;
		return was;
	}

	@Override
	public String describeForDialogue() {
		EmotionType dom = dominantEmotion();
		return "emotion=" + dom.key() + "(" + Math.round(get(dom) * 100) + "%), tone=" + dialogueTone().key()
				+ ", burnout=" + Math.round(burnout * 100) + "%";
	}

	private void nudge(EmotionType type, float delta) {
		float prev = levels.getOrDefault(type, 0.0f);
		float next = clamp01(prev + delta);
		if (next != prev) {
			levels.put(type, next);
			dirty = true;
		}
	}

	private float axisSensitivity(EmotionType type, float delta) {
		if (delta <= 0) {
			return 1.0f;
		}
		return switch (type) {
			case ANGER -> 1.0f - axes.kindness() * 0.45f;
			case OFFENDED -> 1.0f - axes.sociability() * 0.25f;
			case ANXIETY -> 1.0f - axes.courage() * 0.50f;
			case JOY, PLAYFULNESS -> 1.0f + axes.sociability() * 0.30f;
			case AFFECTION, GRATITUDE -> 1.0f + axes.kindness() * 0.30f;
			default -> 1.0f;
		};
	}

	private float baselineFor(EmotionType type) {
		return switch (type) {
			case JOY -> Math.max(0.10f, 0.25f + axes.kindness() * 0.12f);
			case CURIOSITY -> 0.20f;
			case AFFECTION -> Math.max(0.10f, 0.18f + axes.kindness() * 0.10f);
			default -> 0.0f;
		};
	}

	private static float clamp01(float v) {
		return Float.isFinite(v) ? Math.max(0.0f, Math.min(1.0f, v)) : 0.0f;
	}

	private static float round2(float v) {
		return Math.round(v * 100.0f) / 100.0f;
	}
}
