package com.soulmate.feature.requests;

import com.soulmate.SoulMateMod;
import com.soulmate.ai.bt.composite.SequenceNode;
import com.soulmate.ai.bt.leaf.GiveRequestedItemNode;
import com.soulmate.ai.bt.leaf.ReturnToOwnerNode;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.request.CompanionRequestHandler;
import com.soulmate.api.request.RequestContext;
import com.soulmate.api.request.RequestResult;
import com.soulmate.api.task.TaskParamSpec;
import com.soulmate.feature.tasks.FindFoodTask;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * {@code soulmate:ask_for_item} — Soft contextual request asking the companion to share food or items
 * from their inventory. Walks over and hands them over, or politely declines and offers to gather.
 */
public final class AskForItemRequest implements CompanionRequestHandler {
	public static final Identifier ID = SoulMateMod.id("ask_for_item");

	private static final List<TaskParamSpec> PARAMS = List.of(
			TaskParamSpec.string("item", "food", "Item ID, #tag, 'food', 'wood', or 'any'"),
			TaskParamSpec.integer("count", 1, 1, 64, "How many items to ask for")
	);

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public String displayName() {
		return "Ask for Item";
	}

	@Override
	public String description() {
		return "Ask your companion to share food or items from their bag.";
	}

	@Override
	public List<TaskParamSpec> parameters() {
		return PARAMS;
	}

	@Override
	public RequestResult evaluate(RequestContext ctx) {
		String itemSpec = ctx.request().param("item", "food");
		int count = ctx.request().intParam("count", 1, 1, 64);
		int available = ctx.companion().countMatchingItems(itemSpec);

		if (available <= 0) {
			String lower = itemSpec.toLowerCase(Locale.ROOT);
			if (lower.equals("food") || lower.equals("edible")) {
				ctx.companion().social().notifyOwnerLocalized("message.soulmate.request.ask_for_item.no_food");
				return RequestResult.declinedWithSuggestion(
						"",
						VoiceEvent.DECLINE,
						FindFoodTask.ID,
						Map.of("count", Integer.toString(Math.min(count, 16))));
			}
			ctx.companion().social().notifyOwnerLocalized("message.soulmate.request.ask_for_item.missing", itemSpec);
			return RequestResult.declined(
					"",
					VoiceEvent.DECLINE);
		}

		int toBring = Math.min(count, available);
		BtNode subtree = new SequenceNode(List.of(
				new ReturnToOwnerNode(2.4, 1.25, 100L),
				new GiveRequestedItemNode(itemSpec, toBring)
		));
		ctx.companion().social().notifyOwnerLocalized("message.soulmate.request.ask_for_item.bringing", toBring, itemSpec);
		return RequestResult.asyncSubtree(
				"",
				VoiceEvent.AGREE,
				subtree);
	}
}
