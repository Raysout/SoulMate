package com.soulmate.core.skin;

import com.soulmate.SoulMateMod;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

/**
 * World-scoped content-addressed storage for validated custom companion skins ({@code <world>/soulmate/skins/<sha256>.png}).
 * Uses a bounded daemon executor for off-thread validation/IO and enforces disk quotas.
 */
public final class ServerSkinStorage {
	public static final int MAX_STORED_SKINS = 256;
	public static final long MAX_TOTAL_BYTES = 8L * 1024L * 1024L;

	private static volatile ExecutorService ioExecutor = createExecutor();

	private ServerSkinStorage() {
	}

	private static ExecutorService createExecutor() {
		return Executors.newFixedThreadPool(2, r -> {
			Thread t = new Thread(r, "SoulMate-ServerSkinIO");
			t.setDaemon(true);
			return t;
		});
	}

	private static ExecutorService executor() {
		ExecutorService exec = ioExecutor;
		if (exec == null || exec.isShutdown()) {
			synchronized (ServerSkinStorage.class) {
				exec = ioExecutor;
				if (exec == null || exec.isShutdown()) {
					exec = createExecutor();
					ioExecutor = exec;
				}
			}
		}
		return exec;
	}

	public static void shutdown() {
		ExecutorService exec = ioExecutor;
		if (exec != null) {
			exec.shutdownNow();
		}
	}

	public static Path skinsDir(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve("soulmate").resolve("skins");
	}

	public static CompletableFuture<SkinValidator.ValidatedSkin> saveValidatedAsync(Path dir, byte[] rawBytes) {
		return CompletableFuture.supplyAsync(() -> saveValidatedToDir(dir, rawBytes), executor());
	}

	public static CompletableFuture<Optional<byte[]>> loadAsync(Path dir, String sha256Hex) {
		return CompletableFuture.supplyAsync(() -> loadFromDir(dir, sha256Hex), executor());
	}

	public static SkinValidator.ValidatedSkin saveValidated(MinecraftServer server, byte[] rawBytes) {
		return saveValidatedToDir(skinsDir(server), rawBytes);
	}

	public static SkinValidator.ValidatedSkin saveValidatedToDir(Path dir, byte[] rawBytes) {
		SkinValidator.ValidatedSkin validated = SkinValidator.validateAndNormalize(
				rawBytes, SkinValidator.MAX_NETWORK_BYTES);
		Path target = dir.resolve(validated.sha256Hex() + ".png");
		try {
			Files.createDirectories(dir);
			if (!Files.exists(target)) {
				enforceQuota(dir, validated.pngBytes().length);
				Files.write(target, validated.pngBytes());
			}
		} catch (IOException e) {
			SoulMateMod.LOGGER.error("Failed to save companion skin {}: {}", validated.sha256Hex(), e.getMessage());
		}
		return validated;
	}

	public static Optional<byte[]> load(MinecraftServer server, String sha256Hex) {
		return loadFromDir(skinsDir(server), sha256Hex);
	}

	public static Optional<byte[]> loadFromDir(Path dir, String sha256Hex) {
		if (!SkinValidator.isValidSha256Hex(sha256Hex)) {
			return Optional.empty();
		}
		Path file = dir.resolve(sha256Hex + ".png");
		if (!Files.isRegularFile(file)) {
			return Optional.empty();
		}
		try {
			if (Files.size(file) > SkinValidator.MAX_NETWORK_BYTES) {
				return Optional.empty();
			}
			byte[] bytes = Files.readAllBytes(file);
			if (bytes.length > SkinValidator.MAX_NETWORK_BYTES) {
				return Optional.empty();
			}
			return Optional.of(bytes);
		} catch (IOException e) {
			SoulMateMod.LOGGER.warn("Failed to read saved skin {}: {}", sha256Hex, e.getMessage());
			return Optional.empty();
		}
	}

	private static void enforceQuota(Path dir, long incomingBytes) {
		record SkinEntry(Path path, long size, FileTime modified) {
		}
		List<SkinEntry> entries = new ArrayList<>();
		long totalBytes = 0L;
		try (Stream<Path> stream = Files.list(dir)) {
			for (Path p : (Iterable<Path>) stream::iterator) {
				if (!Files.isRegularFile(p) || !p.getFileName().toString().endsWith(".png")) {
					continue;
				}
				try {
					long sz = Files.size(p);
					FileTime mtime = Files.getLastModifiedTime(p);
					entries.add(new SkinEntry(p, sz, mtime));
					totalBytes += sz;
				} catch (IOException ignored) {
				}
			}
		} catch (IOException ignored) {
			return;
		}
		if (entries.size() < MAX_STORED_SKINS && totalBytes + incomingBytes <= MAX_TOTAL_BYTES) {
			return;
		}
		entries.sort(Comparator.comparing(SkinEntry::modified));
		int count = entries.size();
		for (int i = 0; i < entries.size()
				&& (count >= MAX_STORED_SKINS || totalBytes + incomingBytes > MAX_TOTAL_BYTES); i++) {
			SkinEntry oldest = entries.get(i);
			try {
				if (Files.deleteIfExists(oldest.path())) {
					count--;
					totalBytes -= oldest.size();
				}
			} catch (IOException ignored) {
			}
		}
	}
}
