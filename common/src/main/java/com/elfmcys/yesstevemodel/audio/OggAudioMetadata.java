package com.elfmcys.yesstevemodel.audio;

import org.gagravarr.ogg.CRCUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Scans pages once, retaining only the identification prefix and skipping encoded audio bodies. */
record OggAudioMetadata(AudioCodec codec, int sampleRate, long duration) {
    static final OggAudioMetadata UNAVAILABLE = new OggAudioMetadata(AudioCodec.UNDEFINED, 1, 0);
    private static final byte[] OPUS = "OpusHead".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] VORBIS = "vorbis".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] ZERO_CHECKSUM = new byte[4];

    static boolean hasCapture(byte[] data, int offset) {
        return offset >= 0 && data.length - offset >= 4
                && data[offset] == 'O' && data[offset + 1] == 'g'
                && data[offset + 2] == 'g' && data[offset + 3] == 'S';
    }

    static OggAudioMetadata read(byte[] data) throws IOException {
        return read(data, false);
    }

    static boolean validateLegacySound(byte[] data) throws IOException {
        if (!hasCapture(data, 0) || data.length < 27) return false;
        int segments = data[26] & 255;
        int body = 27 + segments;
        if (segments == 0 || body >= data.length) return false;
        int length = Math.min(data[27] & 255, data.length - body);
        boolean opus = length >= OPUS.length && matches(data, body, OPUS);
        boolean vorbis = length >= VORBIS.length + 1 && data[body] == 1 && matches(data, body + 1, VORBIS);
        if (!opus && !vorbis) return false;
        read(data, true);
        return true;
    }

    private static OggAudioMetadata read(byte[] data, boolean checkChecksum) throws IOException {
        // Both supported codecs store their sample rate within the first 30 bytes.
        byte[] identification = new byte[30];
        int identificationLength = 0;
        boolean identificationComplete = false;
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
            int identificationBodyLength = 0;
            boolean readingIdentification = !identificationComplete;
            for (int i = 0; i < segments; i++) {
                int segmentLength = data[offset + 27 + i] & 255;
                bodyLength += segmentLength;
                if (!identificationComplete) {
                    identificationBodyLength += segmentLength;
                    if (segmentLength < 255) identificationComplete = true;
                }
            }
            if (bodyLength > data.length - offset - headerLength) throw new IOException("Truncated Ogg page");
            if (checkChecksum) {
                int checksumOffset = offset + 22;
                int crc = CRCUtils.getCRC(data, offset, checksumOffset, 0);
                crc = CRCUtils.getCRC(ZERO_CHECKSUM, crc);
                crc = CRCUtils.getCRC(data, checksumOffset + 4, offset + headerLength + bodyLength, crc);
                if (crc != readInt(data, checksumOffset)) throw new IOException("Invalid Ogg page checksum");
            }
            if (readingIdentification) {
                int length = Math.min(identificationBodyLength, identification.length - identificationLength);
                System.arraycopy(data, offset + headerLength, identification, identificationLength, length);
                identificationLength += length;
                if (segments == 0) identificationComplete = true;
            }
            long granule = Integer.toUnsignedLong(readInt(data, offset + 6))
                    | (long) readInt(data, offset + 10) << 32;
            if (granule > 0) duration = granule;
            offset += headerLength + bodyLength;
        }
        if (!identificationComplete) throw new IOException("Missing Ogg identification packet");

        AudioCodec codec;
        int sampleRate;
        if (identificationLength >= 19 && matches(identification, 0, OPUS)) {
            codec = AudioCodec.OPUS;
            sampleRate = readInt(identification, 12);
            // The Opus input-rate hint may be absent; the decoder always produces 48 kHz samples.
            if (sampleRate <= 0) sampleRate = 48000;
        } else if (identificationLength >= 30 && identification[0] == 1 && matches(identification, 1, VORBIS)) {
            codec = AudioCodec.VORBIS;
            sampleRate = readInt(identification, 12);
            if (sampleRate <= 0) throw new IOException("Invalid Vorbis sample rate");
        } else {
            throw new IOException("Unsupported Ogg codec");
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
