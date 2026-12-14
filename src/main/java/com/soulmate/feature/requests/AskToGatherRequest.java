package com.soulmate.feature.requests;

import com.soulmate.SoulMateMod;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.request.CompanionRequestHandler;
import com.soulmate.api.request.RequestContext;
import com.soulmate.api.request.RequestResult;
import com.soulmate.api.task.TaskParamSpec;
import com.soulmate.feature.tasks.ChopWoodTask;
import com.soulmate.feature.tasks.FindFoodTask;
import com.soulmate.feature.tasks.MineBlocksTask;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * {@code soulmate:ask_to_gather} — Polite resource gathering request demonstrating the clean
 * {@code Request -> TaskQueue} bridge without duplicating gathering logic.
 */
public final class AskToGatherRequest implements CompanionRequestHandler {
	public static final Identifier ID = SoulMateMod.id("ask_to_gather");

	private static final List<TaskParamSpec> PARAMS = List.of(
			TaskParamSpec.string("resource", "wood", "wood, food, or block ID/#tag (e.g. minecraft:stone)"),
			TaskParamSpec.integer("count", 4, 1, 32, "How many items/blocks to gather")
	);

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public String displayName() {
		return "Ask to Gather";
	}

	@Override
	public String description() {
		return "Politely ask your companion to gather wood, food, or a specific block.";
	}

	@Override
	public List<TaskParamSpec> parameters() {
		return PARAMS;
	}

	@Override
	public RequestResult evaluate(RequestContext ctx) {
		String resource = ctx.request().param("resource", "wood").trim();
		int count = ctx.request().intParam("count", 4, 1, 32);
		String lower = resource.toLowerCase(Locale.ROOT);

		Identifier targetTaskId;
		Map<String, String> taskParams;
		if (lower.equals("wood") || lower.equals("logs") || lower.equals("#minecraft:logs")) {
			targetTaskId = ChopWoodTask.ID;
			taskParams = Map.of("count", Integer.toString(count));
		} else if (lower.equals("food") || lower.equals("eat") || lower.equals("edible")) {
			targetTaskId = FindFoodTask.ID;
			taskParams = Map.of("count", Integer.toString(Math.min(count, 16)));
		} else {
			String blockSpec = lower.indexOf(':') >= 0 || lower.startsWith("#") ? lower : "minecraft:" + lower;
			targetTaskId = MineBlocksTask.ID;
			taskParams = Map.of("target", blockSpec, "count", Integer.toString(count));
		}

		boolean queued = ctx.companion().orders().enqueueOrder(targetTaskId, taskParams);
		if (!queued) {
			ctx.companion().social().notifyOwnerLocalized("message.soulmate.request.ask_to_gather.busy");
			return RequestResult.declined(
					"",
					VoiceEvent.DECLINE);
		}
		ctx.companion().social().notifyOwnerLocalized("message.soulmate.request.ask_to_gather.accepted", count, resource);
		return RequestResult.fulfilled(
				"",
				VoiceEvent.AGREE);
	}
}
