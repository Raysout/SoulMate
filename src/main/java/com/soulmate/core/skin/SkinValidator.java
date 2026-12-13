package com.soulmate.core.skin;

import com.soulmate.api.appearance.SkinModelType;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Iterator;

/**
 * Pure-Java skin validator and normalizer.
 * Validates PNG signature, size limits, 64x64 or legacy 64x32 dimensions (auto-upgraded to 64x64),
 * enforces the safe C2S network limit (<= 24 KB), detects slim/wide arms, and computes SHA-256.
 */
public final class SkinValidator {
	public static final int MAX_DISK_BYTES = 256 * 1024;
	public static final int MAX_NETWORK_BYTES = 24 * 1024;

	private static final byte[] PNG_MAGIC = new byte[] {
			(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
	};

	public record ValidatedSkin(byte[] pngBytes, String sha256Hex, SkinModelType detectedModel) {
	}

	private SkinValidator() {
	}

	public static ValidatedSkin validateAndNormalize(byte[] rawBytes, int maxInputBytes) {
		if (rawBytes == null || rawBytes.length < PNG_MAGIC.length) {
			throw new IllegalArgumentException("Skin data is empty or too short.");
		}
		if (rawBytes.length > maxInputBytes) {
			throw new IllegalArgumentException(
					"Skin file exceeds size limit (" + rawBytes.length + " > " + maxInputBytes + " bytes).");
		}
		if (!hasPngMagic(rawBytes)) {
			throw new IllegalArgumentException("Invalid skin file: missing PNG signature.");
		}

		BufferedImage source;
		int height;
		try (ImageInputStream iis = ImageIO.createImageInputStream(new ByteArrayInputStream(rawBytes))) {
			if (iis == null) {
				throw new IllegalArgumentException("Unreadable PNG stream.");
			}
			Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName("png");
			if (!readers.hasNext()) {
				throw new IllegalStateException("No PNG ImageReader available.");
			}
			ImageReader reader = readers.next();
			try {
				reader.setInput(iis, true, true);
				int width = reader.getWidth(0);
				height = reader.getHeight(0);
				if (width != 64 || (height != 64 && height != 32)) {
					throw new IllegalArgumentException(
							"Unsupported skin dimensions " + width + "x" + height + " (expected 64x64 or 64x32).");
				}
				source = reader.read(0);
			} finally {
				reader.dispose();
			}
		} catch (IOException e) {
			throw new IllegalArgumentException("Could not decode PNG image: " + e.getMessage(), e);
		}
		if (source == null) {
			throw new IllegalArgumentException("Unreadable PNG image.");
		}

		BufferedImage normalized = (height == 32) ? upgradeLegacy64x32(source) : toArgb64x64(source);
		SkinModelType detected = detectModelType(normalized);
		byte[] encoded = encodePng(normalized);
		if (encoded.length > MAX_NETWORK_BYTES) {
			throw new IllegalArgumentException(
					"Normalized skin PNG exceeds 24 KB network limit (" + encoded.length + " bytes).");
		}

		return new ValidatedSkin(encoded, sha256Hex(encoded), detected);
	}

	public static boolean isValidSha256Hex(String value) {
		if (value == null || value.length() != 64) {
			return false;
		}
		for (int i = 0; i < 64; i++) {
			char c = value.charAt(i);
			boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f');
			if (!hex) {
				return false;
			}
		}
		return true;
	}

	private static boolean hasPngMagic(byte[] data) {
		for (int i = 0; i < PNG_MAGIC.length; i++) {
			if (data[i] != PNG_MAGIC[i]) {
				return false;
			}
		}
		return true;
	}

	private static BufferedImage toArgb64x64(BufferedImage src) {
		BufferedImage out = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = out.createGraphics();
		g.drawImage(src, 0, 0, null);
		g.dispose();
		return out;
	}

	private static BufferedImage upgradeLegacy64x32(BufferedImage src) {
		BufferedImage out = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = out.createGraphics();
		g.drawImage(src, 0, 0, null);
		// Copy right leg (0,16,16,16) -> left leg (16,48,16,16)
		g.drawImage(src, 16, 48, 32, 64, 0, 16, 16, 32, null);
		// Copy right arm (40,16,16,16) -> left arm (32,48,16,16)
		g.drawImage(src, 32, 48, 48, 64, 40, 16, 56, 32, null);
		g.dispose();
		return out;
	}

	private static SkinModelType detectModelType(BufferedImage img) {
		// In 64x64 slim skins, columns x=54..55, y=20..31 on the right arm texture are transparent.
		int transparentCount = 0;
		int total = 0;
		for (int x = 54; x <= 55; x++) {
			for (int y = 20; y < 32; y++) {
				int alpha = (img.getRGB(x, y) >>> 24) & 0xFF;
				if (alpha == 0) {
					transparentCount++;
				}
				total++;
			}
		}
		return transparentCount == total ? SkinModelType.SLIM : SkinModelType.WIDE;
	}

	private static byte[] encodePng(BufferedImage img) {
		ByteArrayOutputStream out = new ByteArrayOutputStream(4096);
		try {
			ImageIO.write(img, "PNG", out);
		} catch (IOException e) {
			throw new IllegalStateException("Failed to encode normalized PNG", e);
		}
		return out.toByteArray();
	}

	private static String sha256Hex(byte[] bytes) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
			StringBuilder sb = new StringBuilder(64);
			for (byte b : digest) {
				sb.append(Character.forDigit((b >>> 4) & 0xF, 16));
				sb.append(Character.forDigit(b & 0xF, 16));
			}
			return sb.toString();
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 unavailable", e);
		}
	}
}
