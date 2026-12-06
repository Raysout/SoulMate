package com.soulmate.core.component;

import com.soulmate.api.request.ActiveRequest;
import com.soulmate.api.request.RequestInstance;

import java.util.Optional;

/**
 * Ephemeral runtime state for the companion's active soft request ("Ask" / Попросить).
 * Executed at priority 200 inside {@code ActiveRequestBranchNode}.
 */
public final class RequestQueueComponent {
	private ActiveRequest activeRequest;
	private String lastStatusMessage = "";

	public Optional<ActiveRequest> activeRequest() {
		return Optional.ofNullable(activeRequest);
	}

	public void setActive(ActiveRequest request) {
		this.activeRequest = request;
		this.lastStatusMessage = "Handling " + request.instance().requestId();
	}

	public Optional<RequestInstance> completeActive(String summary) {
		ActiveRequest done = this.activeRequest;
		this.activeRequest = null;
		this.lastStatusMessage = summary != null && !summary.isBlank() ? summary : "Request done";
		return done != null ? Optional.of(done.instance()) : Optional.empty();
	}

	public Optional<RequestInstance> failActive(String reason) {
		ActiveRequest failed = this.activeRequest;
		this.activeRequest = null;
		this.lastStatusMessage = reason != null && !reason.isBlank() ? reason : "Request declined";
		return failed != null ? Optional.of(failed.instance()) : Optional.empty();
	}

	public void clear() {
		this.activeRequest = null;
	}

	public String lastStatusMessage() {
		return lastStatusMessage;
	}
}
