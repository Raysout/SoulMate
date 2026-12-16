package com.soulmate.ai.mind.home;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.soulmate.SoulMateMod;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.mind.MemoryModule;
import com.soulmate.api.mind.MemoryModuleType;
import com.soulmate.api.mind.home.HomeAttachmentSnapshot;
import com.soulmate.api.mind.home.HomeConfirmationState;
import com.soulmate.api.mind.home.HomeEvidence;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Optional;

/**
 * Brain v3 Home Attachment memory module with 2-check hysteresis and relocation support.
 * Prevents transient campfires or temporary beds from overriding an established Home.
 */
public final class HomeAttachmentMemory implements MemoryModule {
	public static final Identifier ID = SoulMateMod.id("home_attachment");
	public static final double SAME_PLACE_RADIUS = 24.0;
	public static final double RELOCATION_MIN_DISTANCE = 48.0;
	public static final int RELOCATION_MIN_NIGHTS = 2;

	public record EvaluationOutcome(
			boolean newlyConfirmed,
			boolean relocated,
			Optional<BlockPos3i> archivedOldHome,
			Optional<BlockPos3i> activeHome) {
		public static final EvaluationOutcome NO_CHANGE =
				new EvaluationOutcome(false, false, Optional.empty(), Optional.empty());
	}

	public static final Codec<HomeAttachmentMemory> CODEC = Codec.STRING.xmap(
			HomeAttachmentMemory::decode, HomeAttachmentMemory::encode);

	public static String encode(HomeAttachmentMemory m) {
		JsonObject root = new JsonObject();
		root.addProperty("schema", 1);
		root.addProperty("state", m.state.serializedName());
		root.addProperty("streak", m.confirmationStreak);
		root.addProperty("nightsActive", m.nightsAtActiveHome);
		root.addProperty("nightsCandidate", m.nightsAtCandidate);
		if (m.activeHome != null) {
			root.add("activeHome", encodePos(m.activeHome));
		}
		if (m.candidateHome != null) {
			root.add("candidateHome", encodePos(m.candidateHome));
		}
		JsonObject ev = new JsonObject();
		ev.add("center", encodePos(m.latestEvidence.center()));
		ev.addProperty("roofWall", m.latestEvidence.roofWallScore());
		ev.addProperty("bed", m.latestEvidence.bedScore());
		ev.addProperty("nights", m.latestEvidence.nightsStayed());
		ev.addProperty("chest", m.latestEvidence.chestScore());
		ev.addProperty("workstation", m.latestEvidence.workstationScore());
		ev.addProperty("cozy", m.latestEvidence.cozyScore());
		ev.addProperty("total", m.latestEvidence.totalScore());
		root.add("evidence", ev);
		return root.toString();
	}

	public static HomeAttachmentMemory decode(String encoded) {
		HomeAttachmentMemory m = new HomeAttachmentMemory();
		if (encoded == null || encoded.isBlank()) {
			return m;
		}
		try {
			JsonElement parsed = JsonParser.parseString(encoded);
			if (parsed == null || !parsed.isJsonObject()) {
				return m;
			}
			JsonObject root = parsed.getAsJsonObject();
			if (root.has("state")) {
				m.state = HomeConfirmationState.fromName(root.get("state").getAsString());
			}
			if (root.has("streak")) {
				m.confirmationStreak = Math.clamp(root.get("streak").getAsInt(), 0, 2);
			}
			if (root.has("nightsActive")) {
				m.nightsAtActiveHome = Math.max(0, root.get("nightsActive").getAsInt());
			}
			if (root.has("nightsCandidate")) {
				m.nightsAtCandidate = Math.max(0, root.get("nightsCandidate").getAsInt());
			}
			if (root.has("activeHome") && root.get("activeHome").isJsonObject()) {
				m.activeHome = decodePos(root.getAsJsonObject("activeHome"));
			}
			if (root.has("candidateHome") && root.get("candidateHome").isJsonObject()) {
				m.candidateHome = decodePos(root.getAsJsonObject("candidateHome"));
			}
			if (root.has("evidence") && root.get("evidence").isJsonObject()) {
				JsonObject ev = root.getAsJsonObject("evidence");
				BlockPos3i c = ev.has("center") && ev.get("center").isJsonObject()
						? decodePos(ev.getAsJsonObject("center"))
						: new BlockPos3i(0, 0, 0);
				m.latestEvidence = new HomeEvidence(
						c,
						ev.has("roofWall") ? ev.get("roofWall").getAsInt() : 0,
						ev.has("bed") ? ev.get("bed").getAsInt() : 0,
						ev.has("nights") ? ev.get("nights").getAsInt() : 0,
						ev.has("chest") ? ev.get("chest").getAsInt() : 0,
						ev.has("workstation") ? ev.get("workstation").getAsInt() : 0,
						ev.has("cozy") ? ev.get("cozy").getAsInt() : 0,
						ev.has("total") ? ev.get("total").getAsInt() : 0);
			}
		} catch (Exception ignored) {
		}
		return m;
	}

	public static final MemoryModuleType<HomeAttachmentMemory> TYPE =
			MemoryModuleType.of(ID, HomeAttachmentMemory::new, CODEC);

	private HomeConfirmationState state = HomeConfirmationState.SEARCHING;
	private BlockPos3i activeHome;
	private BlockPos3i candidateHome;
	private int confirmationStreak = 0;
	private int nightsAtActiveHome = 0;
	private int nightsAtCandidate = 0;
	private HomeEvidence latestEvidence = HomeEvidence.EMPTY;
	private boolean dirty = false;

	public void recordNightSleptNear(BlockPos3i bedPos) {
		if (bedPos == null) {
			return;
		}
		if (activeHome != null && dist(activeHome, bedPos) <= SAME_PLACE_RADIUS) {
			nightsAtActiveHome++;
			dirty = true;
			return;
		}
		if (candidateHome != null && dist(candidateHome, bedPos) <= SAME_PLACE_RADIUS) {
			nightsAtCandidate++;
			dirty = true;
			return;
		}
		// Sleeping in a brand-new distant spot seeds it as a relocation candidate
		candidateHome = bedPos;
		nightsAtCandidate = 1;
		confirmationStreak = 0;
		if (activeHome != null && dist(activeHome, bedPos) >= RELOCATION_MIN_DISTANCE) {
			state = HomeConfirmationState.RELOCATING;
		}
		dirty = true;
	}

	public int nightsForEvaluationAt(BlockPos3i pos) {
		if (pos == null) {
			return 0;
		}
		if (activeHome != null && dist(activeHome, pos) <= SAME_PLACE_RADIUS) {
			return nightsAtActiveHome;
		}
		if (candidateHome != null && dist(candidateHome, pos) <= SAME_PLACE_RADIUS) {
			return nightsAtCandidate;
		}
		return 0;
	}

	/**
	 * Applies a new evidence scan with 2-check hysteresis and safe relocation (> 48 blocks + 2 nights).
	 */
	public EvaluationOutcome applyEvidence(HomeEvidence evidence) {
		if (evidence == null) {
			return EvaluationOutcome.NO_CHANGE;
		}
		this.latestEvidence = evidence;
		dirty = true;

		boolean qualifies = evidence.totalScore() >= HomeEvidenceEvaluator.CONFIRM_SCORE_THRESHOLD;
		BlockPos3i pos = evidence.center();

		// Case 1: No established home yet -> discover with 2-check hysteresis
		if (activeHome == null) {
			if (!qualifies) {
				if (confirmationStreak > 0) {
					confirmationStreak = 0;
					candidateHome = null;
					state = HomeConfirmationState.SEARCHING;
				}
				return EvaluationOutcome.NO_CHANGE;
			}
			if (candidateHome != null && dist(candidateHome, pos) <= SAME_PLACE_RADIUS) {
				confirmationStreak = Math.min(2, confirmationStreak + 1);
				if (confirmationStreak >= 2) {
					activeHome = pos;
					nightsAtActiveHome = Math.max(nightsAtActiveHome, nightsAtCandidate);
					candidateHome = null;
					nightsAtCandidate = 0;
					state = HomeConfirmationState.CONFIRMED;
					return new EvaluationOutcome(true, false, Optional.empty(), Optional.of(activeHome));
				}
				state = HomeConfirmationState.CHECKING_1_OF_2;
				return EvaluationOutcome.NO_CHANGE;
			} else {
				candidateHome = pos;
				confirmationStreak = 1;
				state = HomeConfirmationState.CHECKING_1_OF_2;
				return EvaluationOutcome.NO_CHANGE;
			}
		}

		// Case 2: Already near active home -> keep confirmed
		if (dist(activeHome, pos) <= SAME_PLACE_RADIUS) {
			state = HomeConfirmationState.CONFIRMED;
			confirmationStreak = 2;
			return EvaluationOutcome.NO_CHANGE;
		}

		// Case 3: Distant qualifying spot (> 48 blocks) -> relocation check
		if (qualifies && dist(activeHome, pos) >= RELOCATION_MIN_DISTANCE) {
			if (candidateHome != null && dist(candidateHome, pos) <= SAME_PLACE_RADIUS) {
				confirmationStreak = Math.min(2, confirmationStreak + 1);
				state = HomeConfirmationState.RELOCATING;
				if (confirmationStreak >= 2 && nightsAtCandidate >= RELOCATION_MIN_NIGHTS) {
					BlockPos3i oldHome = activeHome;
					activeHome = pos;
					nightsAtActiveHome = nightsAtCandidate;
					candidateHome = null;
					nightsAtCandidate = 0;
					state = HomeConfirmationState.CONFIRMED;
					return new EvaluationOutcome(false, true, Optional.of(oldHome), Optional.of(activeHome));
				}
			} else {
				candidateHome = pos;
				confirmationStreak = 1;
				state = HomeConfirmationState.RELOCATING;
			}
		}
		return EvaluationOutcome.NO_CHANGE;
	}

	public void resetHome() {
		this.activeHome = null;
		this.candidateHome = null;
		this.confirmationStreak = 0;
		this.nightsAtActiveHome = 0;
		this.nightsAtCandidate = 0;
		this.state = HomeConfirmationState.SEARCHING;
		this.latestEvidence = HomeEvidence.EMPTY;
		this.dirty = true;
	}

	public Optional<BlockPos3i> activeHome() {
		return Optional.ofNullable(activeHome);
	}

	public HomeAttachmentSnapshot snapshot() {
		return new HomeAttachmentSnapshot(
				state,
				Optional.ofNullable(activeHome),
				Optional.ofNullable(candidateHome),
				confirmationStreak,
				latestEvidence,
				nightsAtActiveHome,
				nightsAtCandidate);
	}

	@Override
	public boolean consumeDirty() {
		boolean was = dirty;
		dirty = false;
		return was;
	}

	@Override
	public boolean isEmpty() {
		return activeHome == null && candidateHome == null && latestEvidence.totalScore() == 0;
	}

	@Override
	public String describeForDialogue() {
		if (activeHome != null) {
			return "Confirmed Home at (" + activeHome.x() + ", " + activeHome.y() + ", " + activeHome.z()
					+ "), cozy score=" + latestEvidence.totalScore() + "/100, nights=" + nightsAtActiveHome;
		}
		if (state == HomeConfirmationState.CHECKING_1_OF_2) {
			return "Checking a potential Home spot (1/2 confirmations, score=" + latestEvidence.totalScore() + ")";
		}
		return "Home: not established yet";
	}

	private static double dist(BlockPos3i a, BlockPos3i b) {
		double dx = a.x() - b.x();
		double dy = a.y() - b.y();
		double dz = a.z() - b.z();
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	private static JsonObject encodePos(BlockPos3i p) {
		JsonObject o = new JsonObject();
		o.addProperty("x", p.x());
		o.addProperty("y", p.y());
		o.addProperty("z", p.z());
		return o;
	}

	private static BlockPos3i decodePos(JsonObject o) {
		int x = o.has("x") ? o.get("x").getAsInt() : 0;
		int y = o.has("y") ? o.get("y").getAsInt() : 0;
		int z = o.has("z") ? o.get("z").getAsInt() : 0;
		return new BlockPos3i(x, y, z);
	}
}
