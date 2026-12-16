package com.soulmate.core.skill;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.soulmate.SoulMateMod;
import com.soulmate.api.skill.SkillNodeDefinition;
import com.soulmate.registry.SkillRegistry;
import com.soulmate.registry.SoulMateRegistriesImpl;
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
import java.util.Optional;

/**
 * Server datapack reloader scanning {@code data/<namespace>/soulmate/skills/*.json}
 * and updating {@link SkillRegistry} on world load and {@code /reload}.
 */
public final class SkillDatapackLoader extends SimplePreparableReloadListener<Map<Identifier, SkillNodeDefinition>> {
	public static final Identifier RELOADER_ID = SoulMateMod.id("skills_datapack_loader");
	private static final String FOLDER = "soulmate/skills";
	private static final Logger LOGGER = LoggerFactory.getLogger("soulmate/skills");

	@Override
	protected Map<Identifier, SkillNodeDefinition> prepare(ResourceManager resourceManager, ProfilerFiller profiler) {
		Map<Identifier, SkillNodeDefinition> loaded = new LinkedHashMap<>();
		Map<Identifier, Resource> resources = resourceManager.listResources(FOLDER, path -> path.getPath().endsWith(".json"));
		for (var entry : resources.entrySet()) {
			Identifier fileId = entry.getKey();
			String path = fileId.getPath();
			String prefix = FOLDER + "/";
			if (!path.startsWith(prefix) || !path.endsWith(".json")) {
				continue;
			}
			String rawName = path.substring(prefix.length(), path.length() - ".json".length());
			if (rawName.isBlank()) {
				continue;
			}
			Identifier skillId = Identifier.fromNamespaceAndPath(fileId.getNamespace(), rawName);
			try (Reader reader = entry.getValue().openAsReader()) {
				JsonElement parsed = JsonParser.parseReader(reader);
				if (parsed != null && parsed.isJsonObject()) {
					Optional<SkillNodeDefinition> def = SkillRegistry.parseJson(skillId, parsed.getAsJsonObject());
					if (def.isPresent()) {
						loaded.put(skillId, def.get());
					} else {
						LOGGER.warn("Ignoring invalid skill definition JSON: {}", fileId);
					}
				}
			} catch (Exception ex) {
				LOGGER.error("Failed to parse skill JSON {}: {}", fileId, ex.getMessage());
			}
		}
		return loaded;
	}

	@Override
	protected void apply(Map<Identifier, SkillNodeDefinition> prepared, ResourceManager resourceManager, ProfilerFiller profiler) {
		SoulMateRegistriesImpl.instance().skills().replaceDatapackSkills(prepared);
		LOGGER.info("Loaded {} data-driven companion skill node(s) from datapacks.", prepared.size());
	}
}
