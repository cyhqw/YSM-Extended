package com.elfmcys.yesstevemodel.audio;

import io.netty.buffer.ByteBufInputStream;
import io.netty.buffer.Unpooled;
import org.gagravarr.ogg.OggFile;
import org.gagravarr.opus.OpusAudioData;
import org.gagravarr.opus.OpusFile;
import org.concentus.OpusDecoder;

import javax.sound.sampled.UnsupportedAudioFileException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public class NativeAudioDecoder {
    private boolean inputSet = false;
    private int channels;
    private OggFile oggFile;
    private OpusFile opusFile;
    private OpusDecoder opusDecoder;
    private int sampleOffset;
    private int sampleLimit;
    private short[] decodePcmArray;

    public boolean openStream(ByteBuffer input) {
        if (inputSet) reset();
        try {
            this.oggFile = new OggFile(new ByteBufInputStream(Unpooled.wrappedBuffer(input.slice()), true));

            try {
                this.opusFile = new OpusFile(this.oggFile);
            } catch (IllegalArgumentException e) {
                throw new UnsupportedAudioFileException("File is not a valid Opus audio stream.");
            }

            this.channels = opusFile.getInfo().getNumChannels();
            if (this.channels != 1 && this.channels != 2) {
                throw new UnsupportedAudioFileException("Unsupported Opus channels: " + this.channels);
            }

            this.opusDecoder = new OpusDecoder(48000, this.channels);
            int samples = 5760 * channels;
            if (decodePcmArray == null || decodePcmArray.length < samples) {
                decodePcmArray = new short[samples];
            }
            sampleOffset = sampleLimit = 0;
            this.inputSet = true;
            return true;

        } catch (Exception e) {
            destroyEngines();
            e.printStackTrace();
            return false;
        }
    }

    public int decodeFrame(ByteBuffer output) {
        if (!output.isDirect()) throw new IllegalArgumentException("output is not direct buffer");
        if (!inputSet || opusDecoder == null) return -1;

        try {
            output.order(ByteOrder.LITTLE_ENDIAN);
            int start = output.position();
            while (output.remaining() >= Short.BYTES) {
                // Consume partial packets directly from the decoder's array across read calls.
                while (sampleOffset < sampleLimit && output.remaining() >= Short.BYTES) {
                    short sample = decodePcmArray[sampleOffset++];
                    if (channels == 2) sample = (short) ((sample + decodePcmArray[sampleOffset++]) / 2);
                    output.putShort(sample);
                }
                if (output.remaining() < Short.BYTES) break;

                OpusAudioData audioData = opusFile.getNextAudioPacket();
                if (audioData == null) {
                    break; // EOF
                }

                byte[] data = audioData.getData();
                if (data == null || data.length == 0) continue;

                try {
                    int decodedSamplesPerChannel = opusDecoder.decode(data, 0, data.length, decodePcmArray, 0, 5760, false);
                    if (decodedSamplesPerChannel > 0) {
                        sampleOffset = 0;
                        sampleLimit = decodedSamplesPerChannel * channels;
                    }
                } catch (Exception ex) {
                    System.err.println("Opus decode error on valid payload: " + ex.getMessage());
                }
            }

            return output.position() - start;

        } catch (Exception e) {
            e.printStackTrace();
            return -100;
        }
    }

    public void reset() {
        this.inputSet = false;
        destroyEngines();
    }

    public void destroy() {
        reset();
        decodePcmArray = null;
    }

    private void destroyEngines() {
        try {
            if (this.opusFile != null) this.opusFile.close();
            else if (this.oggFile != null) this.oggFile.close();
        } catch (Throwable ex) {ex.printStackTrace();}
        this.opusDecoder = null;
        this.opusFile = null;
        this.oggFile = null;
        sampleOffset = sampleLimit = 0;
    }
}
