package com.soulmate.feature.requests;

import com.soulmate.SoulMateMod;
import com.soulmate.ai.bt.composite.SequenceNode;
import com.soulmate.ai.bt.leaf.CoverOwnerNode;
import com.soulmate.ai.bt.leaf.ReturnToOwnerNode;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.request.CompanionRequestHandler;
import com.soulmate.api.request.RequestContext;
import com.soulmate.api.request.RequestResult;
import com.soulmate.api.task.TaskParamSpec;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * {@code soulmate:ask_for_help} — Urgent request calling the companion to hurry over and cover the owner.
 * Runs in the priority-200 {@code ActiveRequest} branch, preempting lower-priority orders cleanly.
 */
public final class AskForHelpRequest implements CompanionRequestHandler {
	public static final Identifier ID = SoulMateMod.id("ask_for_help");

	private static final List<TaskParamSpec> PARAMS = List.of(
			TaskParamSpec.integer("duration", 4, 2, 15, "Seconds to stay close and cover you")
	);

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public String displayName() {
		return "Ask for Help";
	}

	@Override
	public String description() {
		return "Call your companion to hurry over and cover you right away.";
	}

	@Override
	public List<TaskParamSpec> parameters() {
		return PARAMS;
	}

	@Override
	public RequestResult evaluate(RequestContext ctx) {
		int durationSeconds = ctx.request().intParam("duration", 4, 2, 15);
		long durationTicks = durationSeconds * 20L;
		BtNode subtree = new SequenceNode(List.of(
				new ReturnToOwnerNode(2.4, 1.35, 100L),
				new CoverOwnerNode(durationTicks)
		));
		ctx.companion().social().notifyOwnerLocalized("message.soulmate.request.ask_for_help.on_way");
		return RequestResult.asyncSubtree(
				"",
				VoiceEvent.AGREE,
				subtree);
	}
}
