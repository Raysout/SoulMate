package com.soulmate.core.progression;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.soulmate.SoulMateMod;
import com.soulmate.api.mind.progression.LifeBranchDefinition;
import com.soulmate.registry.LifeBranchRegistry;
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
 * Server datapack reloader scanning {@code data/<namespace>/soulmate/branches/*.json}
 * and updating {@link LifeBranchRegistry} on world load and {@code /reload}.
 */
public final class LifeBranchDatapackLoader extends SimplePreparableReloadListener<Map<Identifier, LifeBranchDefinition>> {
	public static final Identifier RELOADER_ID = SoulMateMod.id("life_branches_datapack_loader");
	private static final String FOLDER = "soulmate/branches";
	private static final Logger LOGGER = LoggerFactory.getLogger("soulmate/branches");

	@Override
	protected Map<Identifier, LifeBranchDefinition> prepare(ResourceManager resourceManager, ProfilerFiller profiler) {
		Map<Identifier, LifeBranchDefinition> loaded = new LinkedHashMap<>();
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
			Identifier branchId = Identifier.fromNamespaceAndPath(fileId.getNamespace(), rawName);
			try (Reader reader = entry.getValue().openAsReader()) {
				JsonElement parsed = JsonParser.parseReader(reader);
				if (parsed != null && parsed.isJsonObject()) {
					Optional<LifeBranchDefinition> def = LifeBranchRegistry.parseJson(branchId, parsed.getAsJsonObject());
					if (def.isPresent()) {
						loaded.put(branchId, def.get());
					} else {
						LOGGER.warn("Ignoring invalid life branch JSON: {}", fileId);
					}
				}
			} catch (Exception ex) {
				LOGGER.error("Failed to parse life branch JSON {}: {}", fileId, ex.getMessage());
			}
		}
		return loaded;
	}

	@Override
	protected void apply(Map<Identifier, LifeBranchDefinition> prepared, ResourceManager resourceManager, ProfilerFiller profiler) {
		SoulMateRegistriesImpl.instance().lifeBranches().replaceDatapackBranches(prepared);
		LOGGER.info("Loaded {} data-driven companion life branch(es) from datapacks.", prepared.size());
	}
}
