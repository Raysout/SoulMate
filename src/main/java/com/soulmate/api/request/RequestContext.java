package com.soulmate.api.request;

import com.soulmate.api.CompanionView;

import java.util.Objects;

/**
 * Pure API evaluation context passed to a {@link CompanionRequestHandler}.
 */
public record RequestContext(
		CompanionView companion,
		RequestInstance request,
		long gameTime) {

	public RequestContext {
		Objects.requireNonNull(companion, "companion");
		Objects.requireNonNull(request, "request");
	}
}
