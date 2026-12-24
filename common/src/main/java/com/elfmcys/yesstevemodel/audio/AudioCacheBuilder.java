package com.elfmcys.yesstevemodel.audio;

import it.unimi.dsi.fastutil.ints.IntArrayList;

import java.nio.ByteBuffer;

public class AudioCacheBuilder implements AutoCloseable {

    private final AudioStreamCache.CachedAudioStreamProvider cacheProvider;

    private final AudioTrackData trackData;

    private final ByteBuffer audioBuffer;

    private final IntArrayList chunkSizes = new IntArrayList(5);

    private boolean isClosed = false;

    public AudioCacheBuilder(AudioStreamCache.CachedAudioStreamProvider cacheProvider, AudioTrackData trackData) {
        this.cacheProvider = cacheProvider;
        this.trackData = trackData;
        this.audioBuffer = ByteBuffer.allocateDirect(Math.toIntExact(trackData.getDuration() * Short.BYTES));
    }

    public void appendAudio(ByteBuffer samples) {
        if (isClosed || !audioBuffer.hasRemaining()) return;
        int bytes = Math.min(audioBuffer.remaining(), samples.remaining());
        int offset = audioBuffer.position();
        audioBuffer.put(offset, samples, samples.position(), bytes);
        audioBuffer.position(offset + bytes);
        chunkSizes.add(bytes);
    }

    public void flushToCache() {
        if (isClosed) return;
        isClosed = true;
        cacheProvider.cacheAudioData(trackData, audioBuffer.flip(), chunkSizes);
    }

    @Override
    public void close() {
        if (!isClosed) {
            isClosed = true;
            cacheProvider.cancel(trackData);
        }
    }
}
