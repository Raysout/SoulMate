package com.soulmate.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.soulmate.SoulMateMod;
import com.soulmate.ai.sensor.CompanionMemoryKeys;
import com.soulmate.api.appearance.SkinModelType;
import com.soulmate.api.appearance.SkinRef;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.client.network.SoulMateClientNetworking;
import com.soulmate.client.screen.OnboardingScreen;
import com.soulmate.client.skin.AsyncSkinManager;
import com.soulmate.core.audio.CompanionVoiceService;
import com.soulmate.core.audio.CustomVoicePackLoader;
import com.soulmate.core.component.ProfileComponent;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.entity.SoulMateEntities;
import com.soulmate.core.skin.ServerSkinStorage;
import com.soulmate.core.skin.SkinValidator;
import com.soulmate.core.state.CompanionRecord;
import com.soulmate.core.state.WorldCompanionManager;
import com.soulmate.network.SaveProfileC2SPayload;
import com.soulmate.network.SoulMateNetworking;
import com.soulmate.network.UploadSkinC2SPayload;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;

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
import java.util.Map;
import java.util.UUID;

public final class Stage1ClientGameTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		UUID spawnedCompanionUuid;
		TestWorldSave savedWorld;
		Identifier customVoiceId = installTemporaryCustomVoicePack();

		// 1. Enter a brand-new singleplayer world: verify Stage 1 + Stage 2 end-to-end.
		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			savedWorld = singleplayer.getWorldSave();

			// Wait for the 10-tick delayed auto-spawn AND automatic OnboardingScreen popup!
			context.waitForScreen(OnboardingScreen.class);
			context.waitTicks(5);
			context.takeScreenshot("stage2_onboarding_screen");

			// Upload a custom 64x64 slim PNG skin (with outer jacket/hat pixels) + save Female profile + custom voice
			byte[] customSkinPng = generateTestSlimSkinPng();
			SkinValidator.ValidatedSkin validatedSkin =
					SkinValidator.validateAndNormalize(customSkinPng, SkinValidator.MAX_DISK_BYTES);
			assertTrue(validatedSkin.detectedModel() == SkinModelType.SLIM, "Expected SLIM model detection");

			ProfileComponent femaleProfile = new ProfileComponent(
					"Luna",
					ProfileComponent.GENDER_FEMALE,
					customVoiceId,
					new SkinRef(ProfileComponent.SKIN_SOURCE_FILE, validatedSkin.sha256Hex(), SkinModelType.SLIM),
					true);

			context.runOnClient(mc -> {
				ClientPlayNetworking.send(new UploadSkinC2SPayload(
						SoulMateNetworking.PROTOCOL_VERSION, validatedSkin.pngBytes()));
				ClientPlayNetworking.send(new SaveProfileC2SPayload(
						SoulMateNetworking.PROTOCOL_VERSION, femaleProfile));
				mc.gui.setScreen(null);
			});

			// Let server save skin, apply profile, broadcast sync + custom voice, and let client upload DynamicTexture
			context.waitTicks(20);

			spawnedCompanionUuid = singleplayer.getServer().computeOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				assertTrue(player != null, "Expected a logged-in singleplayer player");

				WorldCompanionManager manager = WorldCompanionManager.get(server);
				CompanionRecord record = manager.getRecord(player.getUUID()).orElseThrow();
				CompanionEntity companion = manager.findLoadedCompanion(server, player.getUUID()).orElseThrow();

				assertTrue(companion.profile().configured(), "Companion profile must be marked configured");
				assertTrue("Luna".equals(companion.profile().name()), "Expected companion name 'Luna'");
				assertTrue(ProfileComponent.GENDER_FEMALE.equals(companion.profile().genderId()), "Expected female gender");
				assertTrue(customVoiceId.equals(companion.profile().voicePackId()), "Expected custom voice pack id");
				assertTrue(ServerSkinStorage.load(server, validatedSkin.sha256Hex()).isPresent(),
						"Expected uploaded skin PNG to be persisted in world storage");

				// Trigger built-in female & custom voice playback to verify no OpenAL/Sound errors
				CompanionVoiceService.play(companion, VoiceEvent.AGREE);

				// Place Luna in front & slightly right of the player facing them cleanly (clear of chat box)
				double px = player.getX();
				double py = player.getY();
				double pz = player.getZ();
				companion.snapTo(px - 0.9, py, pz + 2.4, 180.0f, 0.0f);
				companion.setYBodyRot(180.0f);
				companion.setYHeadRot(180.0f);
				companion.getNavigation().stop();
				player.snapTo(px, py, pz, 0.0f, 5.0f);

				// Verify Stage 1 invariants: BT, Blackboard, /companion debug, /companion voices
				List<? extends CompanionEntity> allCompanions =
						player.level().getEntities(SoulMateEntities.COMPANION, e -> true);
				assertTrue(allCompanions.size() == 1, "Expected 1 companion, found " + allCompanions.size());
				long gameTime = companion.level().getGameTime();
				Map<Identifier, String> bb = companion.btRunner().blackboard().snapshot(gameTime);
				assertTrue(Boolean.TRUE.equals(
						companion.btRunner().blackboard().get(CompanionMemoryKeys.OWNER_PRESENT, gameTime).orElse(false)),
						"Expected OWNER_PRESENT=true in Blackboard");
				assertTrue(executeCommand(server, player, "companion debug") == 1, "/companion debug failed");
				assertTrue(executeCommand(server, player, "companion voices") >= 3,
						"/companion voices should report built-in + custom voice packs");

				SoulMateMod.LOGGER.info(
						"[Stage2GameTest] Profile+Skin+CustomVoice verified: name='{}', gender={}, voice={}, skinSha={}",
						companion.profile().name(),
						companion.profile().genderId(),
						companion.profile().voicePackId(),
						validatedSkin.sha256Hex().substring(0, 12));
				return record.companionUuid();
			});

			// Verify client-side profile sync + DynamicTexture registration, frame Luna clearly, and screenshot!
			int companionEntityId = singleplayer.getServer().computeOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				return WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow().getId();
			});

			context.waitFor(mc -> {
				if (mc.level == null) {
					return false;
				}
				var e = mc.level.getEntity(companionEntityId);
				if (!(e instanceof CompanionEntity c)) {
					return false;
				}
				ProfileComponent cp = SoulMateClientNetworking.resolveClientProfile(c);
				Identifier tex = AsyncSkinManager.resolveTexture(cp.skinRef());
				return "Luna".equals(cp.name()) && SoulMateMod.MOD_ID.equals(tex.getNamespace());
			}, 100);

			context.runOnClient(mc -> {
				assertTrue(mc.gui.screen() == null, "OnboardingScreen must remain closed after saving profile");
				CompanionEntity clientCompanion = (CompanionEntity) mc.level.getEntity(companionEntityId);
				ProfileComponent cp = SoulMateClientNetworking.resolveClientProfile(clientCompanion);
				Identifier resolvedTex = AsyncSkinManager.resolveTexture(cp.skinRef());
				SoulMateMod.LOGGER.info(
						"[Stage2GameTest] Client verified: name='{}', model={}, texture={}",
						cp.name(), cp.skinRef().modelType(), resolvedTex);
				assertTrue("Luna".equals(cp.name()), "Client profile name must be 'Luna'");
				assertTrue(SoulMateMod.MOD_ID.equals(resolvedTex.getNamespace()),
						"Client must render dynamic custom skin texture, got " + resolvedTex);
				if (mc.player != null) {
					mc.player.setYRot(0.0f);
					mc.player.setXRot(5.0f);
				}
			});
			context.waitTicks(10);
			context.takeScreenshot("stage2_female_custom_skin");

			// Verify FollowOwnerNode still works seamlessly
			double initialDistSq = singleplayer.getServer().computeOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				int targetX = player.getBlockX() + 10;
				int targetZ = player.getBlockZ();
				int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, targetX, targetZ);
				player.teleportTo(targetX + 0.5, surfaceY + 0.1, targetZ + 0.5);
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				return companion.distanceToSqr(player);
			});

			context.waitTicks(50);

			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				double afterDistSq = companion.distanceToSqr(player);
				assertTrue(afterDistSq < initialDistSq,
						"Expected companion to follow owner (before=" + initialDistSq + ", after=" + afterDistSq + ")");
				assertTrue(executeCommand(server, player, "companion recall") == 1, "/companion recall failed");
			});
		}

		// 2. Reopen the exact same save: verify profile persisted, 0 duplicates, and OnboardingScreen does NOT reopen!
		try (TestSingleplayerContext reopened = savedWorld.open()) {
			context.waitTicks(25);

			context.runOnClient(mc -> assertTrue(!(mc.gui.screen() instanceof OnboardingScreen),
					"OnboardingScreen must NOT reopen once profile.configured == true"));

			reopened.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				WorldCompanionManager manager = WorldCompanionManager.get(server);
				CompanionRecord record = manager.getRecord(player.getUUID()).orElseThrow();
				CompanionEntity companion = manager.findLoadedCompanion(server, player.getUUID()).orElseThrow();

				List<? extends CompanionEntity> allCompanions =
						player.level().getEntities(SoulMateEntities.COMPANION, e -> true);
				assertTrue(allCompanions.size() == 1, "Expected 1 companion after reload, found " + allCompanions.size());
				assertTrue(spawnedCompanionUuid.equals(record.companionUuid()), "Companion UUID must persist");
				assertTrue("Luna".equals(companion.profile().name()), "Companion name 'Luna' must persist across reload");
				assertTrue(companion.profile().configured(), "configured flag must persist across reload");

				SoulMateMod.LOGGER.info(
						"[Stage2GameTest] Reload persistence verified: uuid={}, name='{}', configured={}, count={}",
						companion.getUUID(), companion.profile().name(), companion.profile().configured(), allCompanions.size());
			});
		}
	}

	private static Identifier installTemporaryCustomVoicePack() {
		try {
			Path packDir = SoulMateMod.customVoicesDir().resolve("test_custom");
			Files.createDirectories(packDir);
			try (InputStream in = Stage1ClientGameTest.class.getResourceAsStream(
					"/assets/soulmate/sounds/voice/female/greeting.ogg")) {
				assertTrue(in != null, "Bundled female/greeting.ogg must exist in resources");
				byte[] ogg = in.readAllBytes();
				Files.write(packDir.resolve("greeting.ogg"), ogg);
				Files.write(packDir.resolve("agree.ogg"), ogg);
			}
			Files.writeString(packDir.resolve("pack.json"),
					"{\"displayName\": \"Test Custom Voice\", \"gender\": \"soulmate:female\"}",
					StandardCharsets.UTF_8);
			int found = CustomVoicePackLoader.scanAndRegister(
					SoulMateMod.customVoicesDir(),
					SoulMateRegistriesImpl.instance().voicePacks());
			assertTrue(found >= 1, "Expected CustomVoicePackLoader to find test_custom pack");
			return SoulMateMod.id("custom_voice/test_custom");
		} catch (Exception e) {
			throw new AssertionError("Failed to prepare temporary custom voice pack", e);
		}
	}

	private static byte[] generateTestSlimSkinPng() {
		try {
			BufferedImage img = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = img.createGraphics();
			// Skin tone base
			g.setColor(new Color(245, 206, 180, 255));
			g.fillRect(0, 0, 32, 16); // head
			g.fillRect(40, 16, 14, 16); // right arm (slim: 3px wide, x=54..55 left transparent!)
			g.fillRect(32, 48, 14, 16); // left arm
			// Vibrant teal tunic torso (clearly visible on both body and BuiltinFemaleChestLayer!)
			g.setColor(new Color(45, 160, 175, 255));
			g.fillRect(16, 16, 24, 16);
			// Dark indigo pants
			g.setColor(new Color(48, 52, 96, 255));
			g.fillRect(0, 16, 16, 16);
			g.fillRect(16, 48, 16, 16);
			// Outer hat layer (golden hair crown)
			g.setColor(new Color(230, 175, 65, 255));
			g.fillRect(32, 0, 32, 10);
			// Outer jacket accent stripe
			g.setColor(new Color(240, 220, 120, 255));
			g.fillRect(19, 36, 8, 4);
			// Eyes on head front (8..15, 8..15)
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

	private static int executeCommand(
			net.minecraft.server.MinecraftServer server,
			ServerPlayer player,
			String command) {
		try {
			return server.getCommands().getDispatcher().execute(command, player.createCommandSourceStack());
		} catch (CommandSyntaxException e) {
			throw new AssertionError("Command failed: /" + command, e);
		}
	}

	private static ServerPlayer firstPlayer(net.minecraft.server.MinecraftServer server) {
		List<ServerPlayer> players = server.getPlayerList().getPlayers();
		return players.isEmpty() ? null : players.get(0);
	}

	private static void assertTrue(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError("[Stage2ClientGameTest] " + message);
		}
	}
}
