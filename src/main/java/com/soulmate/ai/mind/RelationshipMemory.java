package com.soulmate.ai.mind;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.soulmate.SoulMateMod;
import com.soulmate.api.mind.MemoryEvent;
import com.soulmate.api.mind.MemoryFact;
import com.soulmate.api.mind.MemoryFactQuery;
import com.soulmate.api.mind.MemoryModule;
import com.soulmate.api.mind.MemoryModuleType;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

public final class RelationshipMemory implements MemoryModule {
	public static final Identifier ID = SoulMateMod.id("relationship");
	private static final int MAX_GIFTS = 16;

	public enum BondTier {
		STRANGER(0.0f),
		ACQUAINTANCE(25.0f),
		PARTNER(55.0f),
		BEST_FRIEND(80.0f),
		SOULMATE(95.0f);

		private final float minBondScore;

		BondTier(float minBondScore) {
			this.minBondScore = minBondScore;
		}

		public static BondTier fromScore(float score) {
			BondTier tier = STRANGER;
			for (BondTier candidate : values()) {
				if (score >= candidate.minBondScore) {
					tier = candidate;
				}
			}
			return tier;
		}
	}

	private record Snapshot(
			float gratitude,
			int sharedRituals,
			int giftsReceived,
			List<String> cherishedGifts) {
	}

	private static final Codec<Snapshot> SNAPSHOT_CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.FLOAT.optionalFieldOf("gratitude", 0.0f).forGetter(Snapshot::gratitude),
			Codec.INT.optionalFieldOf("rituals", 0).forGetter(Snapshot::sharedRituals),
			Codec.INT.optionalFieldOf("gifts", 0).forGetter(Snapshot::giftsReceived),
			Codec.STRING.listOf().optionalFieldOf("gift_ids", List.of()).forGetter(Snapshot::cherishedGifts)
	).apply(instance, Snapshot::new));

	public static final Codec<RelationshipMemory> CODEC =
			SNAPSHOT_CODEC.xmap(RelationshipMemory::fromSnapshot, RelationshipMemory::toSnapshot);

	public static final MemoryModuleType<RelationshipMemory> TYPE =
			MemoryModuleType.reactive(ID, RelationshipMemory::new, CODEC);

	private float gratitude = 0.0f;
	private int sharedRituals = 0;
	private int giftsReceived = 0;
	private final List<String> cherishedGifts = new ArrayList<>();
	private boolean dirty = false;

	@Override
	public void onMemoryEvent(MemoryEvent event) {
		if (event == null) {
			return;
		}
		switch (event.type()) {
			case GREETED_OWNER, CARED_FOR_OWNER -> {
				sharedRituals++;
				dirty = true;
				adjustGratitude(1.5f);
			}
			case PROTECTED_OWNER -> adjustGratitude(2.5f);
			case TASK_COMPLETED -> adjustGratitude(1.0f);
			default -> { }
		}
	}

	public void rememberGift(String itemId) {
		if (itemId == null || itemId.isBlank()) {
			return;
		}
		giftsReceived++;
		cherishedGifts.remove(itemId);
		cherishedGifts.add(itemId);
		while (cherishedGifts.size() > MAX_GIFTS) {
			cherishedGifts.removeFirst();
		}
		dirty = true;
		adjustGratitude(3.5f);
	}

	public void adjustGratitude(float delta) {
		float next = Math.max(-25.0f, Math.min(100.0f, gratitude + delta));
		if (next != gratitude) {
			gratitude = next;
			dirty = true;
		}
	}

	public BondTier bondTier(float currentTrust) {
		float score = currentTrust * 0.75f + Math.max(0.0f, gratitude) * 0.25f + Math.min(10.0f, sharedRituals * 0.5f);
		return BondTier.fromScore(score);
	}

	public float gratitude() {
		return gratitude;
	}

	public int sharedRituals() {
		return sharedRituals;
	}

	public int giftsReceived() {
		return giftsReceived;
	}

	public List<String> cherishedGifts() {
		return List.copyOf(cherishedGifts);
	}

	@Override
	public boolean consumeDirty() {
		boolean was = dirty;
		dirty = false;
		return was;
	}

	@Override
	public boolean isEmpty() {
		return gratitude == 0.0f && sharedRituals == 0 && giftsReceived == 0 && cherishedGifts.isEmpty();
	}

	@Override
	public List<MemoryFact> exportFacts(MemoryFactQuery query) {
		if (isEmpty()) {
			return List.of();
		}
		List<MemoryFact> out = new ArrayList<>(2);
		out.add(new MemoryFact(ID, "shared_rituals", Integer.toString(sharedRituals), 0.62f, query.nowGameTime()));
		if (!cherishedGifts.isEmpty()) {
			out.add(new MemoryFact(ID, "cherished_gifts", String.join(",", cherishedGifts), 0.78f, query.nowGameTime()));
		}
		return out;
	}

	@Override
	public String describeForDialogue() {
		if (isEmpty()) {
			return "";
		}
		return "rituals=" + sharedRituals + ",gifts=" + giftsReceived;
	}

	private Snapshot toSnapshot() {
		return new Snapshot(gratitude, sharedRituals, giftsReceived, List.copyOf(cherishedGifts));
	}

	private static RelationshipMemory fromSnapshot(Snapshot snap) {
		RelationshipMemory mem = new RelationshipMemory();
		if (snap != null) {
			mem.gratitude = snap.gratitude();
			mem.sharedRituals = snap.sharedRituals();
			mem.giftsReceived = snap.giftsReceived();
			mem.cherishedGifts.addAll(snap.cherishedGifts());
		}
		mem.dirty = false;
		return mem;
	}
}
