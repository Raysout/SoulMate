package com.soulmate.client.ui;

import com.soulmate.api.appearance.SkinRef;
import com.soulmate.client.skin.AsyncSkinManager;
import com.soulmate.core.entity.CompanionEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;

import java.util.List;

/**
 * Resolves the live client {@link CompanionEntity} for 3D GUI doll rendering and provides a crisp 2D skin
 * paper-doll fallback when the entity is unloaded or while previewing draft skins in {@code OnboardingScreen}.
 */
public final class CompanionClientResolver {
	private static final ThreadLocal<Boolean> IN_GUI_DOLL_PASS = ThreadLocal.withInitial(() -> Boolean.FALSE);

	private CompanionClientResolver() {
	}

	public static boolean isInGuiDollPass() {
		return Boolean.TRUE.equals(IN_GUI_DOLL_PASS.get());
	}

	public static CompanionEntity resolveLiveEntity(int entityId) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return null;
		}
		if (entityId >= 0) {
			Entity found = mc.level.getEntity(entityId);
			if (found instanceof CompanionEntity companion && companion.isAlive()) {
				return companion;
			}
		}
		if (mc.player != null) {
			List<CompanionEntity> nearby = mc.level.getEntitiesOfClass(
					CompanionEntity.class,
					mc.player.getBoundingBox().inflate(48.0),
					e -> e.isAlive() && e.isOwnedBy(mc.player));
			if (!nearby.isEmpty()) {
				return nearby.getFirst();
			}
		}
		return null;
	}

	public static void renderCompanionDoll(
			GuiGraphicsExtractor g,
			int x0, int y0, int x1, int y1,
			int mouseX, int mouseY,
			int entityId,
			SkinRef fallbackSkin) {
		CompanionEntity entity = resolveLiveEntity(entityId);
		if (entity != null) {
			int boxH = Math.max(24, y1 - y0);
			int size = Math.max(22, Math.min(36, (boxH - 8) / 2));
			IN_GUI_DOLL_PASS.set(Boolean.TRUE);
			try {
				InventoryScreen.extractEntityInInventoryFollowsMouse(
						g, x0, y0, x1, y1, size, 0.0625f, mouseX, mouseY, entity);
			} finally {
				IN_GUI_DOLL_PASS.set(Boolean.FALSE);
			}
			return;
		}
		draw2DSkinDoll(g, fallbackSkin, (x0 + x1) / 2, y1 - 6, Math.max(1, (y1 - y0) / 36));
	}

	public static void draw2DSkinDoll(
			GuiGraphicsExtractor g, SkinRef skinRef, int centerX, int footY, int scale) {
		Identifier tex = AsyncSkinManager.resolveTexture(skinRef);
		int s = Math.max(1, Math.min(3, scale));
		int legW = 4 * s;
		int legH = 12 * s;
		int torsoW = 8 * s;
		int torsoH = 12 * s;
		int armW = (skinRef != null && skinRef.modelType().isSlim() ? 3 : 4) * s;
		int armH = 12 * s;
		int headS = 8 * s;

		int legY = footY - legH;
		int torsoY = legY - torsoH;
		int headY = torsoY - headS;

		// Legs (UV 4,20 -> 4x12)
		g.blit(RenderPipelines.GUI_TEXTURED, tex, centerX - legW, legY, 4.0f, 20.0f, legW, legH, 4, 12, 64, 64);
		g.blit(RenderPipelines.GUI_TEXTURED, tex, centerX, legY, 20.0f, 52.0f, legW, legH, 4, 12, 64, 64);
		// Torso (UV 20,20 -> 8x12) + jacket overlay (UV 20,36)
		g.blit(RenderPipelines.GUI_TEXTURED, tex, centerX - torsoW / 2, torsoY, 20.0f, 20.0f, torsoW, torsoH, 8, 12, 64, 64);
		g.blit(RenderPipelines.GUI_TEXTURED, tex, centerX - torsoW / 2, torsoY, 20.0f, 36.0f, torsoW, torsoH, 8, 12, 64, 64);
		// Arms
		int armU = (skinRef != null && skinRef.modelType().isSlim()) ? 3 : 4;
		g.blit(RenderPipelines.GUI_TEXTURED, tex, centerX - torsoW / 2 - armW, torsoY, 44.0f, 20.0f, armW, armH, armU, 12, 64, 64);
		g.blit(RenderPipelines.GUI_TEXTURED, tex, centerX + torsoW / 2, torsoY, 36.0f, 52.0f, armW, armH, armU, 12, 64, 64);
		// Head (UV 8,8 -> 8x8) + hat layer (UV 40,8 -> 8x8)
		g.blit(RenderPipelines.GUI_TEXTURED, tex, centerX - headS / 2, headY, 8.0f, 8.0f, headS, headS, 8, 8, 64, 64);
		g.blit(RenderPipelines.GUI_TEXTURED, tex, centerX - headS / 2, headY, 40.0f, 8.0f, headS, headS, 8, 8, 64, 64);
	}
}
