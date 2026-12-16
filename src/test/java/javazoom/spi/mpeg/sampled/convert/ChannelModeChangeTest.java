/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package javazoom.spi.mpeg.sampled.convert;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;


/**
 * A stream that changes between mono and stereo part way through: a stereo file, the start of a
 * mono file of the same sample rate, and the stereo file again, joined.
 *
 * @see DecodedMpegAudioInputStream#CHANNEL_MODE_CHANGE
 */
class ChannelModeChangeTest {

    static final String STEREO = "/test2.mp3";
    static final String MONO = "/mono.mp3";
    /** how much of the mono file, which is long */
    static final int MONO_BYTES = 200_000;

    @AfterEach
    void after() {
        System.clearProperty(DecodedMpegAudioInputStream.CHANNEL_MODE_CHANGE);
    }

    static byte[] bytes(String name, int max) throws Exception {
        try (InputStream is = ChannelModeChangeTest.class.getResourceAsStream(name)) {
            assertNotNull(is, name);
            return is.readNBytes(max);
        }
    }

    record Decoded(int channels, long frames) {}

    /** decodes to 16 bit pcm the way an application does, through AudioSystem */
    static Decoded decode(byte[] mp3) throws Exception {
        try (AudioInputStream in = AudioSystem.getAudioInputStream(new ByteArrayInputStream(mp3))) {
            AudioFormat inFormat = in.getFormat();
            AudioFormat outFormat = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED,
                    inFormat.getSampleRate(), 16, inFormat.getChannels(),
                    inFormat.getChannels() * 2, inFormat.getSampleRate(), false);
            try (AudioInputStream out = AudioSystem.getAudioInputStream(outFormat, in)) {
                assertTrue(out instanceof DecodedMpegAudioInputStream, out.getClass().getName());
                long bytes = out.readAllBytes().length;
                return new Decoded(outFormat.getChannels(), bytes / outFormat.getFrameSize());
            }
        }
    }

    @Test
    @DisplayName("stereo, mono, stereo: off skips the mono part, on decodes it into both channels")
    void stereoMonoStereo() throws Exception {
        byte[] stereo = bytes(STEREO, Integer.MAX_VALUE);
        byte[] mono = bytes(MONO, MONO_BYTES);
        ByteArrayOutputStream joined = new ByteArrayOutputStream();
        joined.write(stereo);
        joined.write(mono);
        joined.write(stereo);

        long stereoFrames = decode(stereo).frames();
        long monoFrames = decode(mono).frames();

        Decoded off = decode(joined.toByteArray());
        assertEquals(2, off.channels());

        System.setProperty(DecodedMpegAudioInputStream.CHANNEL_MODE_CHANGE, "true");
        Decoded on = decode(joined.toByteArray());
        assertEquals(2, on.channels());

        // a frame or so either way at each join: a partial frame at a cut, a look-ahead at a change
        long slack = 2 * 2 * 1152;
        assertTrue(off.frames() <= 2 * stereoFrames + slack, off + " vs stereo " + stereoFrames);
        assertTrue(Math.abs(on.frames() - (2 * stereoFrames + monoFrames)) <= slack,
                on + " vs " + (2 * stereoFrames + monoFrames));
        assertTrue(on.frames() - off.frames() >= monoFrames - slack,
                "the mono part is what the option adds: " + on + " - " + off + " vs mono " + monoFrames);
    }
}
