package com.soulmate.client.render;

import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.Identifier;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Extensible client-side registry for visual model layers attached to {@link CompanionEntityRenderer}.
 */
public final class CompanionVisualLayerRegistry {
	@FunctionalInterface
	public interface LayerFactory {
		RenderLayer<CompanionRenderState, CompanionModel> create(
				RenderLayerParent<CompanionRenderState, CompanionModel> parent,
				EntityRendererProvider.Context context);
	}

	private static final Map<Identifier, LayerFactory> LAYERS = new LinkedHashMap<>();

	private CompanionVisualLayerRegistry() {
	}

	public static void register(Identifier id, LayerFactory factory) {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(factory, "factory");
		LAYERS.put(id, factory);
	}

	public static List<LayerFactory> all() {
		return List.copyOf(LAYERS.values());
	}
}
