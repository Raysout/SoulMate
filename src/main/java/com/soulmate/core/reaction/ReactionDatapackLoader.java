package com.soulmate.core.reaction;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.soulmate.SoulMateMod;
import com.soulmate.api.mind.reaction.ReactionDomain;
import com.soulmate.api.mind.reaction.ReactionRuleDefinition;
import com.soulmate.registry.ContextualReactionRegistry;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Server datapack reloader scanning {@code data/<ns>/soulmate/reactions/environment/*.json}
 * and {@code data/<ns>/soulmate/reactions/player/*.json}.
 */
public final class ReactionDatapackLoader
		extends SimplePreparableReloadListener<ReactionDatapackLoader.PreparedPacks> {

	public static final Identifier RELOADER_ID = SoulMateMod.id("reactions_datapack_loader");
	private static final String ENV_FOLDER = "soulmate/reactions/environment";
	private static final String PLAYER_FOLDER = "soulmate/reactions/player";
	private static final Logger LOGGER = LoggerFactory.getLogger("soulmate/reactions");

	private static final List<String> BUILTIN_ENV_PACKS = List.of(
			"weather_sky", "biomes_dimensions", "blocks_cozy",
			"wildlife_mobs", "self_vitals_time", "hazards_discoveries");
	private static final List<String> BUILTIN_PLAYER_PACKS = List.of(
			"player_combat", "player_work_craft", "player_movement_stunts",
			"player_social_food", "player_state_gear", "player_coop_milestones");

	public record PreparedPacks(
			Map<Identifier, ReactionRuleDefinition> envRules,
			Map<Identifier, ReactionRuleDefinition> playerRules) {
	}

	@Override
	protected PreparedPacks prepare(ResourceManager resourceManager, ProfilerFiller profiler) {
		return new PreparedPacks(
				loadFolder(resourceManager, ENV_FOLDER, ReactionDomain.ENVIRONMENT),
				loadFolder(resourceManager, PLAYER_FOLDER, ReactionDomain.PLAYER));
	}

	@Override
	protected void apply(PreparedPacks prepared, ResourceManager resourceManager, ProfilerFiller profiler) {
		SoulMateRegistriesImpl reg = SoulMateRegistriesImpl.instance();
		reg.environmentReactions().replaceDatapackRules(prepared.envRules());
		reg.playerReactions().replaceDatapackRules(prepared.playerRules());
		LOGGER.info("Loaded {} environment reaction(s) and {} player reaction(s) from datapacks.",
				prepared.envRules().size(), prepared.playerRules().size());
	}

	/**
	 * Loads the 12 built-in JSON packs from the mod classpath (used as static defaults &amp; in JUnit tests).
	 */
	public static List<ReactionRuleDefinition> loadBuiltinFromClasspath(ReactionDomain domain) {
		List<String> packs = domain == ReactionDomain.ENVIRONMENT ? BUILTIN_ENV_PACKS : BUILTIN_PLAYER_PACKS;
		String sub = domain == ReactionDomain.ENVIRONMENT ? "environment" : "player";
		List<ReactionRuleDefinition> out = new ArrayList<>();
		ClassLoader cl = ReactionDatapackLoader.class.getClassLoader();
		for (String name : packs) {
			String path = "data/soulmate/soulmate/reactions/" + sub + "/" + name + ".json";
			try (InputStream is = cl.getResourceAsStream(path)) {
				if (is == null) {
					continue;
				}
				try (Reader r = new InputStreamReader(is, StandardCharsets.UTF_8)) {
					JsonElement el = JsonParser.parseReader(r);
					if (el != null && el.isJsonObject()) {
						out.addAll(ContextualReactionRegistry.parsePackJson(
								SoulMateMod.MOD_ID, domain, el.getAsJsonObject()));
					}
				}
			} catch (Exception ex) {
				LOGGER.warn("Failed to load built-in reaction pack {}: {}", path, ex.getMessage());
			}
		}
		return List.copyOf(out);
	}

	private static Map<Identifier, ReactionRuleDefinition> loadFolder(
			ResourceManager resourceManager, String folder, ReactionDomain domain) {
		Map<Identifier, ReactionRuleDefinition> map = new LinkedHashMap<>();
		Map<Identifier, Resource> resources = resourceManager.listResources(folder, p -> p.getPath().endsWith(".json"));
		for (var entry : resources.entrySet()) {
			Identifier fileId = entry.getKey();
			try (Reader reader = entry.getValue().openAsReader()) {
				JsonElement parsed = JsonParser.parseReader(reader);
				if (parsed != null && parsed.isJsonObject()) {
					for (ReactionRuleDefinition rule : ContextualReactionRegistry.parsePackJson(
							fileId.getNamespace(), domain, parsed.getAsJsonObject())) {
						map.put(rule.id(), rule);
					}
				}
			} catch (Exception ex) {
				LOGGER.error("Failed to parse reaction pack {}: {}", fileId, ex.getMessage());
			}
		}
		return map;
	}
}
