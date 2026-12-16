package com.soulmate.client.screen;

import com.soulmate.client.network.SoulMateClientNetworking;
import com.soulmate.client.ui.CompanionClientResolver;
import com.soulmate.client.ui.SoulMateTheme;
import com.soulmate.client.ui.widget.SoulMateButton;
import com.soulmate.core.anim.AnimationClip;
import com.soulmate.core.anim.CompanionAnimState;
import com.soulmate.core.anim.CompanionAnimationClipRegistry;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.network.CompanionUiSnapshot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * Stage 16 in-game Animation Previewer opened via {@code /companion anim preview}:
 * browses all registered {@link AnimationClip}s with 4-layer filtering, live 3D doll playback,
 * play/pause, pagination, and one-click clip reload.
 */
public final class CompanionAnimPreviewScreen extends Screen {
	private static final String[] LAYER_FILTERS = {"ALL", "FULL_BODY", "UPPER_BODY", "HEAD_ONLY", "ADDITIVE_EMOTION"};

	private String activeLayerFilter = "ALL";
	private int page = 0;
	private Identifier selectedClipId;
	private boolean playing = true;
	private float previewElapsedSec = 0f;
	private long lastNanos = System.nanoTime();

	private int panelX, panelY, panelW, panelH;

	public CompanionAnimPreviewScreen() {
		super(Component.translatable("screen.soulmate.anim_preview.title"));
		List<AnimationClip> all = CompanionAnimationClipRegistry.allOrdered();
		if (!all.isEmpty()) {
			selectedClipId = all.get(0).id();
		}
	}

	private List<AnimationClip> filteredClips() {
		List<AnimationClip> all = CompanionAnimationClipRegistry.allOrdered();
		if ("ALL".equals(activeLayerFilter)) {
			return all;
		}
		List<AnimationClip> out = new ArrayList<>();
		for (AnimationClip c : all) {
			if (c.layer().serializedName().equals(activeLayerFilter)) {
				out.add(c);
			}
		}
		return out;
	}

	@Override
	protected void init() {
		panelW = Math.min(430, Math.max(310, this.width - 20));
		panelH = Math.min(248, Math.max(204, this.height - 20));
		panelX = (this.width - panelW) / 2;
		panelY = (this.height - panelH) / 2;

		// Top layer filter pills
		int fx = panelX + 8;
		int fy = panelY + 24;
		int pillGap = 3;
		int pillW = (panelW - 16 - pillGap * (LAYER_FILTERS.length - 1)) / LAYER_FILTERS.length;
		for (int i = 0; i < LAYER_FILTERS.length; i++) {
			String lf = LAYER_FILTERS[i];
			String shortLabel = switch (lf) {
				case "FULL_BODY" -> "Full";
				case "UPPER_BODY" -> "Upper";
				case "HEAD_ONLY" -> "Head";
				case "ADDITIVE_EMOTION" -> "Emotion";
				default -> "All";
			};
			addRenderableWidget(new SoulMateButton(
					fx + i * (pillW + pillGap), fy, pillW, 16,
					Component.literal(shortLabel),
					lf.equals(activeLayerFilter) ? SoulMateButton.Style.PRIMARY_GOLD : SoulMateButton.Style.SECONDARY,
					b -> {
						this.activeLayerFilter = lf;
						this.page = 0;
						rebuildWidgets();
					}));
		}

		// Left clip list (8 items per page)
		List<AnimationClip> clips = filteredClips();
		int perPage = 8;
		int totalPages = Math.max(1, (clips.size() + perPage - 1) / perPage);
		if (page >= totalPages) {
			page = totalPages - 1;
		}
		int start = page * perPage;
		int end = Math.min(clips.size(), start + perPage);
		int listW = 190;
		for (int i = start; i < end; i++) {
			AnimationClip clip = clips.get(i);
			int rowY = panelY + 46 + (i - start) * 20;
			boolean sel = clip.id().equals(selectedClipId);
			addRenderableWidget(new SoulMateButton(
					panelX + 8, rowY, listW, 18,
					Component.literal(clip.id().getPath()),
					sel ? SoulMateButton.Style.PRIMARY_GOLD : SoulMateButton.Style.SECONDARY,
					b -> {
						this.selectedClipId = clip.id();
						this.previewElapsedSec = 0f;
						this.playing = true;
						rebuildWidgets();
					}));
		}

		// Page navigation + Reload + Play/Pause + Close
		int bottomY = panelY + panelH - 24;
		addRenderableWidget(new SoulMateButton(
				panelX + 8, bottomY, 26, 18, Component.literal("◀"), SoulMateButton.Style.SECONDARY,
				b -> { if (page > 0) { page--; rebuildWidgets(); } }));
		addRenderableWidget(new SoulMateButton(
				panelX + 38, bottomY, 26, 18, Component.literal("▶"), SoulMateButton.Style.SECONDARY,
				b -> { if (page + 1 < totalPages) { page++; rebuildWidgets(); } }));

		int rightX = panelX + listW + 16;
		addRenderableWidget(new SoulMateButton(
				rightX, bottomY, 64, 18,
				Component.translatable(playing ? "screen.soulmate.anim_preview.pause" : "screen.soulmate.anim_preview.play"),
				SoulMateButton.Style.PRIMARY_GOLD,
				b -> { playing = !playing; rebuildWidgets(); }));
		addRenderableWidget(new SoulMateButton(
				rightX + 68, bottomY, 76, 18,
				Component.translatable("screen.soulmate.anim_preview.reload"),
				SoulMateButton.Style.SECONDARY,
				b -> {
					CompanionAnimationClipRegistry.loadBuiltinJsonClipsFromClasspath();
					rebuildWidgets();
				}));
		addRenderableWidget(new SoulMateButton(
				panelX + panelW - 58, bottomY, 50, 18,
				Component.translatable("screen.soulmate.config.back"),
				SoulMateButton.Style.SECONDARY,
				b -> onClose()));
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		long now = System.nanoTime();
		float dt = Math.min(0.1f, (now - lastNanos) / 1_000_000_000.0f);
		lastNanos = now;

		g.fill(0, 0, this.width, this.height, SoulMateTheme.BG_BACKDROP);
		SoulMateTheme.drawFramedPanel(g, panelX, panelY, panelW, panelH, SoulMateTheme.PANEL_BG, SoulMateTheme.GOLD_DARK, true);
		g.text(this.font, Component.translatable("screen.soulmate.anim_preview.title", CompanionAnimationClipRegistry.size()),
				panelX + 10, panelY + 8, SoulMateTheme.GOLD_BRIGHT, false);

		int rightX = panelX + 206;
		int rightW = panelW - 214;
		int stageY = panelY + 46;
		int stageH = panelH - 78;
		SoulMateTheme.drawFramedPanel(g, rightX, stageY, rightW, stageH, SoulMateTheme.CARD_INNER, SoulMateTheme.BORDER_SLATE, false);

		AnimationClip clip = selectedClipId != null ? CompanionAnimationClipRegistry.get(selectedClipId).orElse(null) : null;
		if (clip != null) {
			if (playing) {
				previewElapsedSec += dt;
				if (previewElapsedSec > clip.durationSeconds()) {
					previewElapsedSec = clip.looping() ? (previewElapsedSec % clip.durationSeconds()) : 0f;
				}
			}
			String info = clip.id().getPath() + " • " + clip.layer().serializedName();
			g.text(this.font, this.font.plainSubstrByWidth(info, rightW - 10), rightX + 6, stageY + 6, SoulMateTheme.GOLD, false);
			String timeText = String.format("%.2fs / %.2fs", previewElapsedSec, clip.durationSeconds());
			g.text(this.font, timeText, rightX + 6, stageY + stageH - 14, SoulMateTheme.TEXT_SECONDARY, false);
			SoulMateTheme.drawProgressBar(g, rightX + 6, stageY + stageH - 22, rightW - 12, 5,
					clip.durationSeconds() > 0f ? previewElapsedSec / clip.durationSeconds() : 0f, SoulMateTheme.GOLD_BRIGHT);

			// Render live 3D companion doll driven by the selected clip
			CompanionUiSnapshot snap = SoulMateClientNetworking.latestSnapshot();
			int entityId = snap != null ? snap.entityId() : -1;
			CompanionEntity entity = CompanionClientResolver.resolveLiveEntity(entityId);
			if (entity != null) {
				int guiAnimKey = -(entity.getId() + 100_000);
				CompanionAnimState.getOrCreate(guiAnimKey).setSyncedClipTime(
						clip.id(), previewElapsedSec, clip.durationSeconds(), 1.0f);
			}
			CompanionClientResolver.renderCompanionDoll(
					g, rightX + 10, stageY + 18, rightX + rightW - 10, stageY + stageH - 26,
					mouseX, mouseY, entityId, snap != null ? snap.profile().skinRef() : null);
		}

		super.extractRenderState(g, mouseX, mouseY, partialTick);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
