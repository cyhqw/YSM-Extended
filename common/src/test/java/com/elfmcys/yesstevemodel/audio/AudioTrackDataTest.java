package com.elfmcys.yesstevemodel.audio;

import org.gagravarr.ogg.OggFile;
import org.gagravarr.opus.OpusFile;
import org.gagravarr.vorbis.VorbisFile;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;

import static org.junit.jupiter.api.Assertions.*;

class AudioTrackDataTest {
    private static final String OPUS = "/audio/synthetic-tone.opus.ogg";
    private static final String VORBIS = "/assets/yes_steve_model/sounds/empty.ogg";

    @Test
    void ownedSoundsStayLazyAndLegacyConstructorStillCopies() throws Exception {
        byte[] bytes = resource(OPUS);
        AudioTrackData track = AudioTrackData.fromOwnedOgg(bytes);
        assertNotNull(track);
        var field = AudioTrackData.class.getDeclaredField("metadata");
        field.setAccessible(true);
        assertNull(field.get(track));
        ByteBuffer first = track.getData();
        assertNotNull(first);
        assertFalse(first.isDirect());
        assertTrue(first.isReadOnly());
        first.get();
        assertEquals(0, track.getData().position());
        assertNull(field.get(track), "Obtaining bytes must not parse unused sounds");

        ByteBuffer source = ByteBuffer.wrap(new byte[]{1, 2, 3});
        AudioTrackData copied = new AudioTrackData(source, AudioCodec.VORBIS.ordinal(), 44100, 1234);
        source.put(0, (byte) 9);
        assertEquals(1, copied.getData().get(0));
        assertEquals(1234, copied.getDuration());
    }

    @Test
    void pageMetadataMatchesExistingPacketScanForBothCodecs() throws Exception {
        for (String resource : new String[]{OPUS, VORBIS}) {
            byte[] bytes = resource(resource);
            OggAudioMetadata expected = packetMetadata(bytes, resource.equals(OPUS));
            AudioTrackData track = AudioTrackData.fromOwnedOgg(bytes);
            assertNotNull(track);
            assertEquals(expected.codec(), track.getCodec());
            assertEquals(expected.sampleRate(), track.getSampleRate());
            assertEquals(expected.duration(), track.getDuration());
        }
        assertNull(AudioTrackData.fromOwnedOgg(new byte[]{1, 2, 3, 4}));
        AudioTrackData truncated = AudioTrackData.fromOwnedOgg(new byte[]{'O', 'g', 'g', 'S'});
        assertNotNull(truncated);
        assertEquals(AudioCodec.UNDEFINED, truncated.getCodec());
        assertTrue(truncated.getSampleRate() > 0);
    }

    @Test
    void opusDecoderConsumesOwnedHeapBytesWithoutACompressedDirectCopy() throws Exception {
        AudioTrackData track = AudioTrackData.fromOwnedOgg(resource(OPUS));
        assertNotNull(track);
        NativeAudioDecoder decoder = new NativeAudioDecoder();
        try {
            assertTrue(decoder.openStream(track.getData()));
            assertTrue(decoder.decodeFrame(ByteBuffer.allocateDirect(1920)) > 0);
        } finally {
            decoder.destroy();
        }
    }

    private static byte[] resource(String name) throws Exception {
        try (var stream = AudioTrackDataTest.class.getResourceAsStream(name)) {
            assertNotNull(stream, name);
            return stream.readAllBytes();
        }
    }

    private static OggAudioMetadata packetMetadata(byte[] bytes, boolean opus) throws Exception {
        try (OggFile file = new OggFile(new ByteArrayInputStream(bytes))) {
            int rate = opus ? (int) new OpusFile(file).getInfo().getRate()
                    : (int) new VorbisFile(file).getInfo().getRate();
            var reader = file.getPacketReader();
            long duration = 0;
            for (var packet = reader.getNextPacket(); packet != null; packet = reader.getNextPacket()) {
                if (packet.getGranulePosition() > 0) duration = packet.getGranulePosition();
            }
            return new OggAudioMetadata(opus ? AudioCodec.OPUS : AudioCodec.VORBIS, rate, duration);
        }
    }
}
