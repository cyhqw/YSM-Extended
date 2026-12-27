package com.elfmcys.yesstevemodel.audio;

import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;

public class AudioTrackData {

    @Nullable
    private final ByteBuffer data;

    @Nullable
    private final byte[] oggData;

    private volatile OggAudioMetadata metadata;

    public AudioTrackData(@Nullable ByteBuffer byteBuffer, int i, int i2, long j) {
        if (byteBuffer != null) {
            if (i == 2) {
                this.data = ByteBuffer.allocateDirect(byteBuffer.remaining());
            } else {
                this.data = ByteBuffer.allocate(byteBuffer.remaining());
            }
            this.data.duplicate().put(byteBuffer.duplicate());
        } else {
            this.data = null;
        }
        this.oggData = null;
        AudioCodec codec = switch (i) {
            case 1 -> AudioCodec.VORBIS;
            case 2 -> AudioCodec.OPUS;
            default -> AudioCodec.UNDEFINED;
        };
        this.metadata = new OggAudioMetadata(codec, i2, j);
    }

    private AudioTrackData(byte[] data) {
        this.oggData = data;
        this.data = ByteBuffer.wrap(data).asReadOnlyBuffer();
    }

    /** Holds model bytes immutably. No packets or samples are read during model loading. */
    @Nullable
    public static AudioTrackData fromOwnedOgg(@Nullable byte[] data) {
        return data != null && OggAudioMetadata.hasCapture(data, 0) ? new AudioTrackData(data) : null;
    }

    public static boolean validateLegacySound(byte[] data) throws IOException {
        return OggAudioMetadata.validateLegacySound(data);
    }

    private OggAudioMetadata metadata() {
        OggAudioMetadata current = metadata;
        if (current != null) return current;
        synchronized (this) {
            if (metadata == null) {
                try {
                    metadata = OggAudioMetadata.read(oggData);
                } catch (Exception invalidAudio) {
                    // Invalid optional sounds remain unavailable, as with eager model parsing.
                    metadata = OggAudioMetadata.UNAVAILABLE;
                }
            }
            return metadata;
        }
    }

    public long getDuration() {
        return metadata().duration();
    }

    public int getSampleRate() {
        return metadata().sampleRate();
    }

    public AudioCodec getCodec() {
        return metadata().codec();
    }

    public int encodedBytes() {
        return data == null ? 0 : data.remaining();
    }

    @Nullable
    public ByteBuffer getData() {
        return data == null ? null : data.duplicate();
    }
}
