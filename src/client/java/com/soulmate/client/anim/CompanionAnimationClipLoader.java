package com.soulmate.client.anim;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.soulmate.SoulMateMod;
import com.soulmate.core.anim.AnimationClip;
import com.soulmate.core.anim.CompanionAnimationClipRegistry;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.Reader;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Client resource-pack reload listener scanning {@code assets/<namespace>/soulmate/animations/*.json}
 * and loading optional custom or override {@link AnimationClip}s into {@link CompanionAnimationClipRegistry}.
 */
public final class CompanionAnimationClipLoader extends SimplePreparableReloadListener<Map<Identifier, AnimationClip>> {
	public static final Identifier RELOADER_ID = SoulMateMod.id("animation_clips_loader");
	private static final String FOLDER = "soulmate/animations";
	private static final Logger LOGGER = LoggerFactory.getLogger("soulmate/animations");

	@Override
	protected Map<Identifier, AnimationClip> prepare(ResourceManager resourceManager, ProfilerFiller profiler) {
		Map<Identifier, AnimationClip> loaded = new LinkedHashMap<>();
		Map<Identifier, Resource> resources = resourceManager.listResources(FOLDER, path -> path.getPath().endsWith(".json"));
		String prefix = FOLDER + "/";
		for (var entry : resources.entrySet()) {
			Identifier fileId = entry.getKey();
			String path = fileId.getPath();
			if (!path.startsWith(prefix) || !path.endsWith(".json")) {
				continue;
			}
			String rawName = path.substring(prefix.length(), path.length() - ".json".length());
			if (rawName.isBlank()) {
				continue;
			}
			Identifier clipId = Identifier.fromNamespaceAndPath(fileId.getNamespace(), rawName);
			try (Reader reader = entry.getValue().openAsReader()) {
				JsonElement parsed = JsonParser.parseReader(reader);
				if (parsed != null && parsed.isJsonObject()) {
					loaded.put(clipId, AnimationClip.fromJson(clipId, parsed.getAsJsonObject()));
				}
			} catch (Exception ex) {
				LOGGER.warn("Failed to parse animation clip JSON {}: {}", fileId, ex.getMessage());
			}
		}
		return loaded;
	}

	@Override
	protected void apply(Map<Identifier, AnimationClip> prepared, ResourceManager resourceManager, ProfilerFiller profiler) {
		CompanionAnimationClipRegistry.replaceResourcePackClips(prepared);
		if (!prepared.isEmpty()) {
			LOGGER.info("Loaded {} SoulMate resource-pack animation clip(s).", prepared.size());
		}
	}
}
