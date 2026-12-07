package com.soulmate.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.soulmate.SoulMateMod;
import com.soulmate.core.audio.CustomVoicePackLoader;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.state.WorldCompanionManager;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Shared helpers for modular SoulMate ClientGameTest scenarios.
 */
final class GameTestSupport {
	private GameTestSupport() {
	}

	static Identifier installTemporaryCustomVoicePack() {
		try {
			Path packDir = SoulMateMod.customVoicesDir().resolve("test_custom");
			Files.createDirectories(packDir);
			try (InputStream in = Stage1ClientGameTest.class.getResourceAsStream(
					"/assets/soulmate/sounds/voice/female/greeting.ogg")) {
				assertTrue(in != null, "Bundled female/greeting.ogg must exist");
				byte[] ogg = in.readAllBytes();
				Files.write(packDir.resolve("greeting.ogg"), ogg);
				Files.write(packDir.resolve("agree.ogg"), ogg);
			}
			Files.writeString(packDir.resolve("pack.json"),
					"{\"displayName\": \"Test Custom Voice\", \"gender\": \"soulmate:female\"}",
					StandardCharsets.UTF_8);
			CustomVoicePackLoader.scanAndRegister(
					SoulMateMod.customVoicesDir(), SoulMateRegistriesImpl.instance().voicePacks());
			return SoulMateMod.id("custom_voice/test_custom");
		} catch (Exception e) {
			throw new AssertionError("Failed to prepare temporary custom voice pack", e);
		}
	}

	static byte[] generateTestSlimSkinPng() {
		try {
			BufferedImage img = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = img.createGraphics();
			g.setColor(new Color(245, 206, 180, 255));
			g.fillRect(0, 0, 32, 16);
			g.fillRect(40, 16, 14, 16);
			g.fillRect(32, 48, 14, 16);
			g.setColor(new Color(45, 160, 175, 255));
			g.fillRect(16, 16, 24, 16);
			g.setColor(new Color(48, 52, 96, 255));
			g.fillRect(0, 16, 16, 16);
			g.fillRect(16, 48, 16, 16);
			g.setColor(new Color(230, 175, 65, 255));
			g.fillRect(32, 0, 32, 10);
			g.setColor(new Color(240, 220, 120, 255));
			g.fillRect(19, 36, 8, 4);
			g.setColor(new Color(30, 60, 140, 255));
			g.fillRect(9, 11, 2, 2);
			g.fillRect(13, 11, 2, 2);
			g.dispose();

			ByteArrayOutputStream out = new ByteArrayOutputStream();
			ImageIO.write(img, "PNG", out);
			return out.toByteArray();
		} catch (Exception e) {
			throw new AssertionError("Failed to generate test skin PNG", e);
		}
	}

	static void waitForTaskStartedAndCompleted(
			TestSingleplayerContext singleplayer, Identifier expectedTaskId, int timeoutTicks) {
		singleplayer.getServer().waitFor(server -> {
			ServerPlayer player = firstPlayer(server);
			if (player == null) {
				return false;
			}
			CompanionEntity companion = WorldCompanionManager.get(server)
					.findLoadedCompanion(server, player.getUUID()).orElse(null);
			return companion != null && companion.taskQueue().activeTask()
					.map(t -> expectedTaskId.equals(t.taskId())).orElse(false);
		}, 60);

		singleplayer.getServer().waitFor(server -> {
			ServerPlayer player = firstPlayer(server);
			if (player == null) {
				return false;
			}
			CompanionEntity companion = WorldCompanionManager.get(server)
					.findLoadedCompanion(server, player.getUUID()).orElse(null);
			return companion != null && companion.taskQueue().activeTask().isEmpty();
		}, timeoutTicks);
	}

	static void waitForRequestCompleted(TestSingleplayerContext singleplayer, int timeoutTicks) {
		singleplayer.getServer().waitFor(server -> {
			ServerPlayer player = firstPlayer(server);
			if (player == null) {
				return false;
			}
			CompanionEntity companion = WorldCompanionManager.get(server)
					.findLoadedCompanion(server, player.getUUID()).orElse(null);
			return companion != null && companion.requestQueue().activeRequest().isPresent();
		}, 60);

		singleplayer.getServer().waitFor(server -> {
			ServerPlayer player = firstPlayer(server);
			if (player == null) {
				return false;
			}
			CompanionEntity companion = WorldCompanionManager.get(server)
					.findLoadedCompanion(server, player.getUUID()).orElse(null);
			return companion != null && companion.requestQueue().activeRequest().isEmpty();
		}, timeoutTicks);
	}

	static int executeCommand(MinecraftServer server, ServerPlayer player, String command) {
		try {
			return server.getCommands().getDispatcher().execute(command, player.createCommandSourceStack());
		} catch (CommandSyntaxException e) {
			throw new AssertionError("Command failed: /" + command, e);
		}
	}

	static ServerPlayer firstPlayer(MinecraftServer server) {
		List<ServerPlayer> players = server.getPlayerList().getPlayers();
		return players.isEmpty() ? null : players.get(0);
	}

	static void assertTrue(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError("[SoulMateGameTest] " + message);
		}
	}
}
