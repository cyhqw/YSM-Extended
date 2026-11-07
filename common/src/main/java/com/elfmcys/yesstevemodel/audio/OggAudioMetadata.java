package com.elfmcys.yesstevemodel.audio;

import org.gagravarr.ogg.OggFile;
import org.gagravarr.ogg.OggPacket;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Reads one identification packet, then skips encoded page bodies rather than materializing audio packets. */
record OggAudioMetadata(AudioCodec codec, int sampleRate, long duration) {
    static final OggAudioMetadata UNAVAILABLE = new OggAudioMetadata(AudioCodec.UNDEFINED, 1, 0);
    private static final byte[] OPUS = "OpusHead".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] VORBIS = "vorbis".getBytes(StandardCharsets.US_ASCII);

    static boolean hasCapture(byte[] data, int offset) {
        return offset >= 0 && data.length - offset >= 4
                && data[offset] == 'O' && data[offset + 1] == 'g'
                && data[offset + 2] == 'g' && data[offset + 3] == 'S';
    }

    static OggAudioMetadata read(byte[] data) throws IOException {
        byte[] identification;
        try (OggFile file = new OggFile(new ByteArrayInputStream(data))) {
            OggPacket packet = file.getPacketReader().getNextPacket();
            if (packet == null) throw new IOException("Missing Ogg identification packet");
            identification = packet.getData();
        }

        AudioCodec codec;
        int sampleRate;
        if (identification.length >= 19 && matches(identification, 0, OPUS)) {
            codec = AudioCodec.OPUS;
            sampleRate = readInt(identification, 12);
            // The Opus input-rate hint may be absent; the decoder always produces 48 kHz samples.
            if (sampleRate <= 0) sampleRate = 48000;
        } else if (identification.length >= 30 && identification[0] == 1 && matches(identification, 1, VORBIS)) {
            codec = AudioCodec.VORBIS;
            sampleRate = readInt(identification, 12);
            if (sampleRate <= 0) throw new IOException("Invalid Vorbis sample rate");
        } else {
            throw new IOException("Unsupported Ogg codec");
        }

        long duration = 0;
        int offset = 0;
        while (offset < data.length) {
            if (data.length - offset < 27 || !hasCapture(data, offset) || data[offset + 4] != 0) {
                throw new IOException("Invalid Ogg page header");
            }
            int segments = data[offset + 26] & 255;
            int headerLength = 27 + segments;
            if (headerLength > data.length - offset) throw new IOException("Truncated Ogg segment table");
            int bodyLength = 0;
            for (int i = 0; i < segments; i++) bodyLength += data[offset + 27 + i] & 255;
            if (bodyLength > data.length - offset - headerLength) throw new IOException("Truncated Ogg page");
            long granule = Integer.toUnsignedLong(readInt(data, offset + 6))
                    | (long) readInt(data, offset + 10) << 32;
            if (granule > 0) duration = granule;
            offset += headerLength + bodyLength;
        }
        return new OggAudioMetadata(codec, sampleRate, duration);
    }

    private static boolean matches(byte[] bytes, int offset, byte[] signature) {
        for (int i = 0; i < signature.length; i++) {
            if (bytes[offset + i] != signature[i]) return false;
        }
        return true;
    }

    private static int readInt(byte[] bytes, int offset) {
        return (bytes[offset] & 255) | (bytes[offset + 1] & 255) << 8
                | (bytes[offset + 2] & 255) << 16 | (bytes[offset + 3] & 255) << 24;
    }
}
