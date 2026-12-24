package com.elfmcys.yesstevemodel.audio;

import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.util.ResourceCleanupHelper;
import com.mojang.blaze3d.systems.RenderSystem;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.client.Minecraft;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.UnsupportedAudioFileException;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class AudioStreamCache {

    private static final IdentityHashMap<ModelAssembly, WeakReference<CachedAudioStreamProvider>> providerCache = new IdentityHashMap<>();

    public static IAudioStreamProvider getOrCreateProvider(ModelAssembly renderContext) {
        CachedAudioStreamProvider existingProvider;
        RenderSystem.assertOnRenderThread();
        WeakReference<CachedAudioStreamProvider> weakReference = providerCache.get(renderContext);
        if (weakReference != null && (existingProvider = weakReference.get()) != null) {
            return existingProvider;
        }
        CachedAudioStreamProvider newProvider = new CachedAudioStreamProvider();
        ResourceCleanupHelper.registerCleanup(newProvider, renderContext, it -> {
            Minecraft.getInstance().execute(() -> {
                providerCache.remove(it);
            });
        });
        providerCache.put(renderContext, new WeakReference<>(newProvider));
        return newProvider;
    }

    public static class CachedAudioStreamProvider implements IAudioStreamProvider {

        private final ConcurrentHashMap<AudioTrackData, CachedAudioEntry> cachedEntries = new ConcurrentHashMap<>();

        private final Set<AudioTrackData> pendingTracks = ConcurrentHashMap.newKeySet();

        CachedAudioStreamProvider() {
        }

        public void cacheAudioData(AudioTrackData trackData, ByteBuffer byteBuffer, IntArrayList intArrayList) {
            this.cachedEntries.put(trackData, new CachedAudioEntry(byteBuffer, new AudioFormat(pcmRate(trackData), 16, 1, true, false), intArrayList));
            this.pendingTracks.remove(trackData);
        }

        private static int pcmRate(AudioTrackData track) {
            // Opus granules and the decoder use 48 kHz regardless of the source rate in OpusHead.
            return track.getCodec() == AudioCodec.OPUS ? 48000 : track.getSampleRate();
        }

        void cancel(AudioTrackData track) {
            pendingTracks.remove(track);
        }

        @Override
        public IAudioStreamSupport createAudioStream(AudioTrackData trackData) throws UnsupportedAudioFileException, IOException {
            CachedAudioEntry audioEntry = cachedEntries.get(trackData);
            if (audioEntry != null) {
                return new SeekableAudioStream(audioEntry.audioData.duplicate(), audioEntry.seekPositions, audioEntry.audioFormat);
            }
            int rate = pcmRate(trackData);
            long samples = trackData.getDuration();
            boolean cache = samples > 0 && samples <= 4L * rate && samples <= 1_048_576
                    && pendingTracks.add(trackData);
            try {
                AudioCacheBuilder builder = cache ? new AudioCacheBuilder(this, trackData) : null;
                return switch (trackData.getCodec()) {
                    case VORBIS -> new OggVorbisAudioStream(trackData.getData(), builder);
                    case OPUS -> new OggOpusAudioStream(trackData.getData(), builder);
                    default -> throw new UnsupportedAudioFileException();
                };
            } catch (IOException | UnsupportedAudioFileException | RuntimeException | Error failure) {
                if (cache) cancel(trackData);
                throw failure;
            }
        }

        private record CachedAudioEntry(ByteBuffer audioData, AudioFormat audioFormat, IntArrayList seekPositions) {
        }
    }
}