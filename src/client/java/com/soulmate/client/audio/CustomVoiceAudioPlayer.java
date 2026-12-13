package com.soulmate.client.audio;

import com.soulmate.SoulMateMod;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.core.audio.CustomVoicePackLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import org.lwjgl.openal.AL10;

import javax.sound.sampled.AudioFormat;
import java.io.BufferedInputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Plays user-added mono OGG voice files from {@code config/soulmate/voices/<pack>/<event>.ogg}
 * using Minecraft's bundled JOrbis decoder and OpenAL 3D audio, with automatic fallback to registered SoundEvents.
 */
public final class CustomVoiceAudioPlayer {
	private static final long MAX_OGG_FILE_BYTES = 2L * 1024L * 1024L;

	private record ActiveSource(int sourceId, int bufferId, int entityId, boolean uiPreview) {
	}

	private static final ExecutorService DECODE_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "SoulMate-VoiceDecoder");
		t.setDaemon(true);
		return t;
	});

	private static final List<ActiveSource> ACTIVE_SOURCES = new ArrayList<>();

	private CustomVoiceAudioPlayer() {
	}

	public static void playInWorld(int companionEntityId, Identifier voicePackId, VoiceEvent event, Identifier fallbackSoundId) {
		Minecraft mc = Minecraft.getInstance();
		Optional<Path> oggPath = CustomVoicePackLoader.resolveCustomOggFile(
				SoulMateMod.customVoicesDir(), voicePackId, event);
		if (oggPath.isEmpty()) {
			playFallbackSound(mc, companionEntityId, fallbackSoundId);
			return;
		}
		decodeAndPlay(oggPath.get(), companionEntityId, false, fallbackSoundId);
	}

	public static void playUiPreview(Identifier voicePackId, VoiceEvent event, Identifier fallbackSoundId) {
		Minecraft mc = Minecraft.getInstance();
		Optional<Path> oggPath = CustomVoicePackLoader.resolveCustomOggFile(
				SoulMateMod.customVoicesDir(), voicePackId, event);
		if (oggPath.isEmpty()) {
			SoundEvent sound = BuiltInRegistries.SOUND_EVENT.getValue(fallbackSoundId);
			if (sound != null) {
				mc.getSoundManager().play(SimpleSoundInstance.forUI(sound, 1.0f));
			}
			return;
		}
		decodeAndPlay(oggPath.get(), -1, true, fallbackSoundId);
	}

	private static void decodeAndPlay(Path oggFile, int entityId, boolean uiPreview, Identifier fallbackSoundId) {
		DECODE_EXECUTOR.execute(() -> {
			try {
				if (Files.size(oggFile) > MAX_OGG_FILE_BYTES) {
					SoulMateMod.LOGGER.warn("Skipping custom OGG voice {} exceeding {} bytes", oggFile, MAX_OGG_FILE_BYTES);
					Minecraft mc = Minecraft.getInstance();
					mc.execute(() -> playFallbackSound(mc, entityId, fallbackSoundId));
					return;
				}
				try (InputStream in = new BufferedInputStream(Files.newInputStream(oggFile));
						JOrbisAudioStream stream = new JOrbisAudioStream(in)) {
					AudioFormat format = stream.getFormat();
					ByteBuffer pcm = stream.readAll();
					int alFormat = resolveAlFormat(format);
					int sampleRate = (int) format.getSampleRate();

					Minecraft mc = Minecraft.getInstance();
					mc.execute(() -> playPcmOnClientThread(mc, pcm, alFormat, sampleRate, entityId, uiPreview, fallbackSoundId));
				}
			} catch (Exception e) {
				SoulMateMod.LOGGER.warn("Failed to play custom OGG voice {}: {}", oggFile, e.getMessage());
				Minecraft mc = Minecraft.getInstance();
				mc.execute(() -> playFallbackSound(mc, entityId, fallbackSoundId));
			}
		});
	}

	private static void playPcmOnClientThread(
			Minecraft mc,
			ByteBuffer pcm,
			int alFormat,
			int sampleRate,
			int entityId,
			boolean uiPreview,
			Identifier fallbackSoundId) {
		reapFinishedSources();
		float gain = mc.options.getFinalSoundSourceVolume(SoundSource.NEUTRAL) * 0.9f;
		if (gain <= 0.001f) {
			return;
		}
		int bufferId = 0;
		int sourceId = 0;
		boolean registered = false;
		try {
			AL10.alGetError(); // clear stale error flag
			bufferId = AL10.alGenBuffers();
			sourceId = AL10.alGenSources();
			if (bufferId == 0 || sourceId == 0 || AL10.alGetError() != AL10.AL_NO_ERROR) {
				playFallbackSound(mc, entityId, fallbackSoundId);
				return;
			}
			AL10.alBufferData(bufferId, alFormat, pcm, sampleRate);
			AL10.alSourcei(sourceId, AL10.AL_BUFFER, bufferId);
			AL10.alSourcef(sourceId, AL10.AL_GAIN, gain);

			if (uiPreview || mc.level == null) {
				AL10.alSourcei(sourceId, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
				AL10.alSource3f(sourceId, AL10.AL_POSITION, 0.0f, 0.0f, 0.0f);
			} else {
				Entity entity = mc.level.getEntity(entityId);
				if (entity != null) {
					AL10.alSourcei(sourceId, AL10.AL_SOURCE_RELATIVE, AL10.AL_FALSE);
					AL10.alSource3f(sourceId, AL10.AL_POSITION, (float) entity.getX(), (float) entity.getEyeY(), (float) entity.getZ());
					AL10.alSourcef(sourceId, AL10.AL_REFERENCE_DISTANCE, 4.0f);
					AL10.alSourcef(sourceId, AL10.AL_MAX_DISTANCE, 32.0f);
					AL10.alSourcef(sourceId, AL10.AL_ROLLOFF_FACTOR, 1.0f);
				} else {
					AL10.alSourcei(sourceId, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
					AL10.alSource3f(sourceId, AL10.AL_POSITION, 0.0f, 0.0f, 0.0f);
				}
			}

			AL10.alSourcePlay(sourceId);
			if (AL10.alGetError() != AL10.AL_NO_ERROR) {
				playFallbackSound(mc, entityId, fallbackSoundId);
				return;
			}
			ACTIVE_SOURCES.add(new ActiveSource(sourceId, bufferId, entityId, uiPreview));
			registered = true;
		} catch (Throwable t) {
			SoulMateMod.LOGGER.warn("OpenAL playback error for custom voice: {}", t.getMessage());
			playFallbackSound(mc, entityId, fallbackSoundId);
		} finally {
			if (!registered) {
				safeDelete(sourceId, bufferId);
			}
		}
	}

	public static void onClientTick(Minecraft mc) {
		if (ACTIVE_SOURCES.isEmpty()) {
			return;
		}
		float gain = mc.options.getFinalSoundSourceVolume(SoundSource.NEUTRAL) * 0.9f;
		Iterator<ActiveSource> it = ACTIVE_SOURCES.iterator();
		while (it.hasNext()) {
			ActiveSource src = it.next();
			int state = AL10.alGetSourcei(src.sourceId(), AL10.AL_SOURCE_STATE);
			if (state != AL10.AL_PLAYING) {
				safeDelete(src.sourceId(), src.bufferId());
				it.remove();
				continue;
			}
			AL10.alSourcef(src.sourceId(), AL10.AL_GAIN, gain);
			if (!src.uiPreview() && mc.level != null && src.entityId() >= 0) {
				Entity entity = mc.level.getEntity(src.entityId());
				if (entity != null) {
					AL10.alSource3f(src.sourceId(), AL10.AL_POSITION,
							(float) entity.getX(), (float) entity.getEyeY(), (float) entity.getZ());
				}
			}
		}
	}

	public static void stopAll() {
		Minecraft mc = Minecraft.getInstance();
		Runnable cleanup = () -> {
			for (ActiveSource src : ACTIVE_SOURCES) {
				try {
					AL10.alSourceStop(src.sourceId());
				} catch (Throwable ignored) {
				}
				safeDelete(src.sourceId(), src.bufferId());
			}
			ACTIVE_SOURCES.clear();
		};
		if (mc != null && !mc.isSameThread()) {
			mc.execute(cleanup);
		} else {
			cleanup.run();
		}
	}

	private static void safeDelete(int sourceId, int bufferId) {
		try {
			if (sourceId != 0) {
				AL10.alDeleteSources(sourceId);
			}
			if (bufferId != 0) {
				AL10.alDeleteBuffers(bufferId);
			}
		} catch (Throwable ignored) {
		}
	}

	private static void playFallbackSound(Minecraft mc, int entityId, Identifier fallbackSoundId) {
		SoundEvent sound = BuiltInRegistries.SOUND_EVENT.getValue(fallbackSoundId);
		if (sound == null) {
			return;
		}
		if (mc.level != null && entityId >= 0) {
			Entity entity = mc.level.getEntity(entityId);
			if (entity != null) {
				mc.level.playLocalSound(entity, sound, SoundSource.NEUTRAL, 1.0f, 1.0f);
				return;
			}
		}
		mc.getSoundManager().play(SimpleSoundInstance.forUI(sound, 1.0f));
	}

	private static int resolveAlFormat(AudioFormat format) {
		boolean stereo = format.getChannels() > 1;
		boolean bits16 = format.getSampleSizeInBits() == 16;
		if (stereo) {
			return bits16 ? AL10.AL_FORMAT_STEREO16 : AL10.AL_FORMAT_STEREO8;
		}
		return bits16 ? AL10.AL_FORMAT_MONO16 : AL10.AL_FORMAT_MONO8;
	}

	private static void reapFinishedSources() {
		Iterator<ActiveSource> it = ACTIVE_SOURCES.iterator();
		while (it.hasNext()) {
			ActiveSource src = it.next();
			int state = AL10.alGetSourcei(src.sourceId(), AL10.AL_SOURCE_STATE);
			if (state != AL10.AL_PLAYING) {
				safeDelete(src.sourceId(), src.bufferId());
				it.remove();
			}
		}
	}

	public static void shutdown() {
		stopAll();
		DECODE_EXECUTOR.shutdownNow();
	}
}
