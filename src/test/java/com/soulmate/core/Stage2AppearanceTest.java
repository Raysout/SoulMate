package com.soulmate.core;

import com.soulmate.SoulMateMod;
import com.soulmate.api.appearance.SkinModelType;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.appearance.VoicePack;
import com.soulmate.core.audio.CustomVoicePackLoader;
import com.soulmate.core.component.ProfileComponent;
import com.soulmate.core.skin.SkinValidator;
import com.soulmate.registry.VoicePackRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Stage2AppearanceTest {
	@Test
	void skinValidatorHandles64x64WideSlimAndLegacy64x32() throws Exception {
		byte[] widePng = makeSkinPng(64, 64, false);
		SkinValidator.ValidatedSkin wide = SkinValidator.validateAndNormalize(widePng, SkinValidator.MAX_DISK_BYTES);
		assertEquals(SkinModelType.WIDE, wide.detectedModel());
		assertTrue(SkinValidator.isValidSha256Hex(wide.sha256Hex()));
		assertTrue(wide.pngBytes().length <= SkinValidator.MAX_NETWORK_BYTES);

		byte[] slimPng = makeSkinPng(64, 64, true);
		SkinValidator.ValidatedSkin slim = SkinValidator.validateAndNormalize(slimPng, SkinValidator.MAX_DISK_BYTES);
		assertEquals(SkinModelType.SLIM, slim.detectedModel());

		byte[] legacyPng = makeSkinPng(64, 32, false);
		SkinValidator.ValidatedSkin upgraded = SkinValidator.validateAndNormalize(legacyPng, SkinValidator.MAX_DISK_BYTES);
		BufferedImage decoded = ImageIO.read(new java.io.ByteArrayInputStream(upgraded.pngBytes()));
		assertEquals(64, decoded.getWidth());
		assertEquals(64, decoded.getHeight());
	}

	@Test
	void skinValidatorRejectsInvalidFiles() throws Exception {
		assertThrows(IllegalArgumentException.class,
				() -> SkinValidator.validateAndNormalize("not a png".getBytes(StandardCharsets.UTF_8), SkinValidator.MAX_DISK_BYTES));

		byte[] wrongDims = makeSkinPng(128, 128, false);
		assertThrows(IllegalArgumentException.class,
				() -> SkinValidator.validateAndNormalize(wrongDims, SkinValidator.MAX_DISK_BYTES));

		byte[] widePng = makeSkinPng(64, 64, false);
		assertThrows(IllegalArgumentException.class,
				() -> SkinValidator.validateAndNormalize(widePng, 16));

		assertFalse(SkinValidator.isValidSha256Hex("../etc/passwd"));
	}

	@Test
	void skinValidatorRejectsPngDecompressionBombBeforeDecoding() {
		byte[] bombHeader = makePngBombHeader(30000, 30000);
		IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
				() -> SkinValidator.validateAndNormalize(bombHeader, SkinValidator.MAX_DISK_BYTES));
		assertTrue(ex.getMessage().contains("30000x30000"), "Unexpected error: " + ex.getMessage());
	}

	private static byte[] makePngBombHeader(int width, int height) {
		java.nio.ByteBuffer buf = java.nio.ByteBuffer.allocate(33);
		// PNG magic
		buf.put(new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A});
		// IHDR chunk length = 13
		buf.putInt(13);
		int crcStart = buf.position();
		buf.put(new byte[] {'I', 'H', 'D', 'R'});
		buf.putInt(width);
		buf.putInt(height);
		buf.put((byte) 8); // bit depth
		buf.put((byte) 6); // color type RGBA
		buf.put((byte) 0); // compression
		buf.put((byte) 0); // filter
		buf.put((byte) 0); // interlace
		java.util.zip.CRC32 crc = new java.util.zip.CRC32();
		crc.update(buf.array(), crcStart, 17);
		buf.putInt((int) crc.getValue());
		return buf.array();
	}

	@Test
	void customVoicePackLoaderDiscoversPacksAndPreventsTraversal(@TempDir Path tempDir) throws Exception {
		Path packDir = tempDir.resolve("my_anime_voice");
		Files.createDirectories(packDir);
		Files.write(packDir.resolve("greeting.ogg"), new byte[] {0x4F, 0x67, 0x67, 0x53});
		Files.write(packDir.resolve("hurt.ogg"), new byte[] {0x4F, 0x67, 0x67, 0x53});
		Files.writeString(packDir.resolve("pack.json"),
				"{\"displayName\": \"Aria Custom\", \"gender\": \"soulmate:female\"}", StandardCharsets.UTF_8);

		VoicePackRegistry registry = new VoicePackRegistry();
		int loaded = CustomVoicePackLoader.scanAndRegister(tempDir, registry);
		assertEquals(1, loaded);
		assertTrue(Files.isRegularFile(tempDir.resolve("README.txt")));

		VoicePack pack = registry.get(SoulMateMod.id("custom_voice/my_anime_voice")).orElseThrow();
		assertEquals("Aria Custom", pack.displayName());
		assertEquals(ProfileComponent.GENDER_FEMALE, pack.defaultGenderId());
		assertTrue(pack.userCustomPack());
		assertTrue(pack.soundFor(VoiceEvent.GREETING).isPresent());
		assertTrue(pack.soundFor(VoiceEvent.HURT).isPresent());

		// Missing agree.ogg falls back to greeting.ogg
		Path resolvedAgree = CustomVoicePackLoader.resolveCustomOggFile(tempDir, pack.id(), VoiceEvent.AGREE).orElseThrow();
		assertEquals("greeting.ogg", resolvedAgree.getFileName().toString());

		// Traversal attempt is blocked
		assertTrue(CustomVoicePackLoader.resolveCustomOggFile(
				tempDir, SoulMateMod.id("custom_voice/../../evil"), VoiceEvent.GREETING).isEmpty());
	}

	@Test
	void profileSanitizesName() {
		assertEquals("Friend", ProfileComponent.sanitizeName("   "));
		assertEquals("A".repeat(24), ProfileComponent.sanitizeName("A".repeat(40)));
	}

	private static byte[] makeSkinPng(int w, int h, boolean slim) throws Exception {
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		g.setColor(new Color(220, 180, 150, 255));
		g.fillRect(0, 0, w, h);
		if (slim && w == 64 && h == 64) {
			// Clear columns x=54..55, y=20..31 to match Alex/slim arm layout
			for (int x = 54; x <= 55; x++) {
				for (int y = 20; y < 32; y++) {
					img.setRGB(x, y, 0x00000000);
				}
			}
		}
		g.dispose();
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(img, "PNG", out);
		return out.toByteArray();
	}
}
