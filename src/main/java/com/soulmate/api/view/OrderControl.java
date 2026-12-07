package com.soulmate.api.view;

import com.soulmate.api.request.ActiveRequest;
import com.soulmate.api.task.TaskInstance;
import net.minecraft.resources.Identifier;

import java.util.Map;
import java.util.Optional;

/**
 * Active order and contextual request lifecycle controls.
 */
public interface OrderControl {
	Optional<TaskInstance> activeTask();

	boolean enqueueOrder(Identifier taskId, Map<String, String> params);

	void completeActiveTask(String summary);

	void failActiveTask(String reason);

	Optional<ActiveRequest> activeRequest();

	void completeActiveRequest(String summary);

	void failActiveRequest(String reason);
}
