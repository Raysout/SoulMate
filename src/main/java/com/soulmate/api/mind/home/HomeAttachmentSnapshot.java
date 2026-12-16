package com.soulmate.api.mind.home;

import com.soulmate.api.bt.BlockPos3i;

import java.util.Optional;

/**
 * Immutable snapshot of the companion's Home Attachment state for UI, dialogue, and impulses.
 */
public record HomeAttachmentSnapshot(
		HomeConfirmationState state,
		Optional<BlockPos3i> activeHome,
		Optional<BlockPos3i> candidateHome,
		int confirmationStreak,
		HomeEvidence evidence,
		int nightsAtActiveHome,
		int nightsAtCandidate) {

	public static final HomeAttachmentSnapshot EMPTY = new HomeAttachmentSnapshot(
			HomeConfirmationState.SEARCHING,
			Optional.empty(),
			Optional.empty(),
			0,
			HomeEvidence.EMPTY,
			0,
			0);

	public HomeAttachmentSnapshot {
		state = state != null ? state : HomeConfirmationState.SEARCHING;
		activeHome = activeHome != null ? activeHome : Optional.empty();
		candidateHome = candidateHome != null ? candidateHome : Optional.empty();
		confirmationStreak = Math.clamp(confirmationStreak, 0, 2);
		evidence = evidence != null ? evidence : HomeEvidence.EMPTY;
		nightsAtActiveHome = Math.max(0, nightsAtActiveHome);
		nightsAtCandidate = Math.max(0, nightsAtCandidate);
	}
}
