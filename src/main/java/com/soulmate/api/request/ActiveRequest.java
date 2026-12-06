package com.soulmate.api.request;

import com.soulmate.api.bt.BtNode;

import java.util.Objects;

/**
 * Active asynchronous request running inside the priority-200 {@code ActiveRequest} BT branch.
 */
public record ActiveRequest(RequestInstance instance, BtNode subtree) {
	public ActiveRequest {
		Objects.requireNonNull(instance, "instance");
		Objects.requireNonNull(subtree, "subtree");
	}
}
