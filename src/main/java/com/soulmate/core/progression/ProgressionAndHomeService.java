package com.soulmate.core.progression;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.soulmate.SoulMateMod;
import com.soulmate.ai.mind.WaypointMemory;
import com.soulmate.ai.mind.emotion.EmotionPersonalityMemory;
import com.soulmate.ai.mind.home.HomeAttachmentMemory;
import com.soulmate.ai.mind.home.HomeEvidenceEvaluator;
import com.soulmate.ai.mind.progression.BranchProgressionMemory;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.mind.Gesture;
import com.soulmate.api.mind.PointOfInterest;
import com.soulmate.api.mind.emotion.EmotionType;
import com.soulmate.api.mind.home.HomeAttachmentSnapshot;
import com.soulmate.api.mind.home.HomeEvidence;
import com.soulmate.api.mind.progression.BranchProgressSnapshot;
import com.soulmate.api.mind.progression.LearningMoment;
import com.soulmate.api.mind.progression.LifeBranchDefinition;
import com.soulmate.api.mind.progression.ObservationEvent;
import com.soulmate.api.ui.CompanionUiDataProvider;
import com.soulmate.config.SoulMateConfig;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.state.WorldCompanionManager;
import com.soulmate.network.LearningMomentS2CPayload;
import com.soulmate.network.SoulMateNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Optional;

/**
 * Server-side orchestrator for Brain v3 observational learning, visible learning moments,
 * periodic Home Attachment v2 scans, and the {@code soulmate:progression_home} UI data provider.
 */
public final class ProgressionAndHomeService {
	public static final Identifier UI_SECTION_ID = SoulMateMod.id("progression_home");
	private static final double OBSERVATION_RANGE_SQ = 16.0 * 16.0;

	private ProgressionAndHomeService() {
	}

	public static void onOwnerBrokeBlock(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state) {
		if (level == null || player == null || pos == null || state == null) {
			return;
		}
		Identifier branchId = classifyBrokenBlock(state);
		if (branchId == null) {
			return;
		}
		float xp = LifeBranchDefinition.MINER.equals(branchId) && isOreBlock(state) ? 10.0f : 6.0f;
		recordOwnerActivity(level, player, branchId, "break_block", xp, new BlockPos3i(pos.getX(), pos.getY(), pos.getZ()));
	}

	public static void onOwnerKilledHostile(ServerLevel level, ServerPlayer player, BlockPos pos) {
		if (level == null || player == null || pos == null) {
			return;
		}
		recordOwnerActivity(level, player, LifeBranchDefinition.PROTECTOR, "kill_hostile", 10.0f,
				new BlockPos3i(pos.getX(), pos.getY(), pos.getZ()));
	}

	public static void onOwnerKilledPassive(ServerLevel level, ServerPlayer player, BlockPos pos) {
		if (level == null || player == null || pos == null) {
			return;
		}
		recordOwnerActivity(level, player, LifeBranchDefinition.HUNTER, "hunt_animal", 8.0f,
				new BlockPos3i(pos.getX(), pos.getY(), pos.getZ()));
	}

	public static void onOwnerSleptAt(ServerLevel level, ServerPlayer player, BlockPos bedPos) {
		if (level == null || player == null || bedPos == null) {
			return;
		}
		var server = level.getServer();
		if (server == null) {
			return;
		}
		CompanionEntity companion = WorldCompanionManager.get(server).resolveExistingCompanion(player);
		if (companion == null || companion.level() != level) {
			return;
		}
		HomeAttachmentMemory homeMem = companion.brain().memoryStore().get(HomeAttachmentMemory.TYPE);
		homeMem.recordNightSleptNear(new BlockPos3i(bedPos.getX(), bedPos.getY(), bedPos.getZ()));
		evaluateHomeAround(level, companion, bedPos);
	}

	public static void recordOwnerActivity(
			ServerLevel level,
			ServerPlayer player,
			Identifier branchId,
			String actionTag,
			float baseXp,
			BlockPos3i pos) {
		var server = level.getServer();
		if (server == null) {
			return;
		}
		CompanionEntity companion = WorldCompanionManager.get(server).resolveExistingCompanion(player);
		if (companion == null || companion.level() != level || !companion.isAlive()) {
			return;
		}
		double dx = companion.getX() - player.getX();
		double dy = companion.getY() - player.getY();
		double dz = companion.getZ() - player.getZ();
		if (dx * dx + dy * dy + dz * dz > OBSERVATION_RANGE_SQ) {
			return;
		}

		long now = level.getGameTime();
		BranchProgressionMemory prog = companion.brain().memoryStore().get(BranchProgressionMemory.TYPE);
		prog.engagementTracker().recordOwnerAction(branchId, pos, now);

		// At Lv. 0 the companion watches curiously (look at owner's action + curiosity bump)
		if (prog.rawLevel(branchId) == 0) {
			companion.asView().body().lookAt(pos.x() + 0.5, pos.y() + 0.5, pos.z() + 0.5);
			companion.brain().memoryStore().peek(EmotionPersonalityMemory.TYPE)
					.ifPresent(emo -> emo.applyDelta(EmotionType.CURIOSITY, 0.03f, "observing_owner"));
		}

		Optional<LearningMoment> momentOpt = prog.recordObservation(
				new ObservationEvent(branchId, actionTag, baseXp, pos, now, false));
		momentOpt.ifPresent(moment -> onLearningMoment(level, player, companion, moment));
	}

	public static void onLearningMoment(
			ServerLevel level,
			ServerPlayer owner,
			CompanionEntity companion,
			LearningMoment moment) {
		companion.brain().memoryStore().peek(EmotionPersonalityMemory.TYPE).ifPresent(emo -> {
			emo.applyDelta(EmotionType.PRIDE, 0.22f, "learned_" + moment.branchId().getPath());
			emo.applyDelta(EmotionType.JOY, 0.16f, "learned_" + moment.branchId().getPath());
		});
		if (!SoulMateConfig.current().progressionAndCoop().showLearningMoments()) {
			return;
		}
		companion.asView().body().playGesture(Gesture.CELEBRATE, 40);
		companion.asView().social().playVoice(VoiceEvent.TASK_DONE);
		level.sendParticles(ParticleTypes.HAPPY_VILLAGER,
				companion.getX(), companion.getY() + 1.2, companion.getZ(),
				10, 0.4, 0.4, 0.4, 0.05);
		if (owner != null && !owner.isRemoved()) {
			Component branchName = Component.translatable(
					"branch." + moment.branchId().getNamespace() + "." + moment.branchId().getPath() + ".name");
			owner.sendSystemMessage(Component.translatable(
					"message.soulmate.learning_moment",
					companion.profile().name(),
					branchName,
					moment.newLevel()));
			if (ServerPlayNetworking.canSend(owner, LearningMomentS2CPayload.TYPE)) {
				ServerPlayNetworking.send(owner, new LearningMomentS2CPayload(
						SoulMateNetworking.PROTOCOL_VERSION,
						moment.branchId(),
						moment.newLevel(),
						moment.viaObservation(),
						companion.profile().name()));
			}
		}
	}

	/**
	 * Invoked every 200 ticks from {@code CompanionBrain} to evaluate Home Attachment v2 near owner/companion.
	 */
	public static void evaluateHomeAround(ServerLevel level, CompanionEntity companion, BlockPos center) {
		if (level == null || companion == null || center == null) {
			return;
		}
		if (!SoulMateConfig.current().progressionAndCoop().homeDiscoveryEnabled()) {
			return;
		}
		HomeAttachmentMemory homeMem = companion.brain().memoryStore().get(HomeAttachmentMemory.TYPE);
		BlockPos3i center3i = new BlockPos3i(center.getX(), center.getY(), center.getZ());
		int nights = homeMem.nightsForEvaluationAt(center3i);
		HomeEvidence evidence = HomeEvidenceEvaluator.scanAround(level, center, nights);
		HomeAttachmentMemory.EvaluationOutcome outcome = homeMem.applyEvidence(evidence);

		long now = level.getGameTime();
		if (outcome.relocated() && outcome.archivedOldHome().isPresent() && outcome.activeHome().isPresent()) {
			WaypointMemory waypoints = companion.brain().memoryStore().get(WaypointMemory.TYPE);
			waypoints.rememberWaypoint("old_home", outcome.archivedOldHome().get(), now);
			waypoints.rememberWaypoint("home", outcome.activeHome().get(), now);
			companion.brain().spatialMemory().rememberAnchor(PointOfInterest.Kind.BED, outcome.activeHome().get(), now);
		} else if (outcome.newlyConfirmed() && outcome.activeHome().isPresent()) {
			WaypointMemory waypoints = companion.brain().memoryStore().get(WaypointMemory.TYPE);
			waypoints.rememberWaypoint("home", outcome.activeHome().get(), now);
			companion.brain().spatialMemory().rememberAnchor(PointOfInterest.Kind.BED, outcome.activeHome().get(), now);
			companion.brain().memoryStore().peek(EmotionPersonalityMemory.TYPE).ifPresent(emo -> {
				emo.applyDelta(EmotionType.JOY, 0.18f, "home_confirmed");
				emo.applyDelta(EmotionType.AFFECTION, 0.14f, "home_confirmed");
			});
		}
	}

	public static CompanionUiDataProvider uiDataProvider() {
		return new CompanionUiDataProvider(UI_SECTION_ID, view -> {
			if (view == null) {
				return "";
			}
			BranchProgressionMemory prog = view.mind().memories().get(BranchProgressionMemory.TYPE);
			HomeAttachmentMemory homeMem = view.mind().memories().get(HomeAttachmentMemory.TYPE);
			return encodeUiSectionJson(prog, homeMem.snapshot(), view.mind().situation().updatedGameTime());
		});
	}

	public static String encodeUiSectionJson(
			BranchProgressionMemory prog,
			HomeAttachmentSnapshot home,
			long gameTime) {
		JsonObject root = new JsonObject();
		JsonArray branches = new JsonArray();
		for (BranchProgressSnapshot s : prog.allSnapshots()) {
			JsonObject b = new JsonObject();
			b.addProperty("id", s.branchId().toString());
			b.addProperty("lv", s.level());
			b.addProperty("xp", Math.round(s.xp()));
			b.addProperty("next", Math.round(s.xpToNext()));
			b.addProperty("ok", s.unlocked());
			branches.add(b);
		}
		root.add("branches", branches);
		prog.activeProactiveBranch(gameTime).ifPresent(id -> root.addProperty("coop", id.toString()));

		JsonObject h = new JsonObject();
		h.addProperty("state", home.state().serializedName());
		h.addProperty("streak", home.confirmationStreak());
		h.addProperty("nights", home.nightsAtActiveHome());
		h.addProperty("candNights", home.nightsAtCandidate());
		home.activeHome().ifPresent(p -> h.addProperty("pos", p.x() + ", " + p.y() + ", " + p.z()));
		home.candidateHome().ifPresent(p -> h.addProperty("cand", p.x() + ", " + p.y() + ", " + p.z()));
		HomeEvidence ev = home.evidence();
		h.addProperty("roof", ev.roofWallScore());
		h.addProperty("bed", ev.bedScore());
		h.addProperty("chest", ev.chestScore());
		h.addProperty("work", ev.workstationScore());
		h.addProperty("cozy", ev.cozyScore());
		h.addProperty("total", ev.totalScore());
		root.add("home", h);
		return root.toString();
	}

	private static Identifier classifyBrokenBlock(BlockState state) {
		if (state.is(BlockTags.LOGS)) {
			return LifeBranchDefinition.LUMBERJACK;
		}
		if (state.getBlock() instanceof CropBlock || state.is(BlockTags.CROPS)) {
			return LifeBranchDefinition.GARDENER;
		}
		if (isOreBlock(state) || state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.MINEABLE_WITH_PICKAXE)) {
			return LifeBranchDefinition.MINER;
		}
		return null;
	}

	private static boolean isOreBlock(BlockState state) {
		if (state.is(BlockTags.IRON_ORES) || state.is(BlockTags.COPPER_ORES) || state.is(BlockTags.GOLD_ORES)) {
			return true;
		}
		String path = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
		return path.endsWith("_ore") || path.equals("ancient_debris");
	}
}
