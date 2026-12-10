// SPDX-License-Identifier: Apache-2.0
package io.github.mikaelnelson.aqaradoorbell.talk;

import java.io.IOException;
import java.util.List;

/**
 * AAC-LC at 16 kHz mono, as the doorbell's speaker takes it. A seam, so the talk channel runs in tests on the plain
 * JVM; on the panel it is Android's own encoder (MediaCodecAac).
 */
public interface AacEncoder {
    /** Samples per AAC frame. */
    int FRAME_SAMPLES = 1024;
    int RATE = 16000;

    /** One frame of FRAME_SAMPLES samples in; the ADTS frames the encoder has ready out, which may lag a frame or two. */
    void encode(short[] pcm, List<byte[]> out) throws IOException;

    void release();

    /** The 7-byte ADTS header for one raw AAC-LC frame of rawLength bytes, 16 kHz, mono, no CRC. */
    static byte[] adts(byte[] raw, int offset, int rawLength) {
        int length = rawLength + 7;
        int profile = 1;  // AAC LC: object type 2, written as type - 1
        int rateIndex = 8;  // 16000 Hz
        int channels = 1;
        byte[] frame = new byte[length];
        frame[0] = (byte) 0xFF;
        frame[1] = (byte) 0xF1;  // MPEG-4, layer 0, no CRC
        frame[2] = (byte) ((profile << 6) | (rateIndex << 2) | (channels >> 2));
        frame[3] = (byte) (((channels & 3) << 6) | (length >> 11));
        frame[4] = (byte) ((length >> 3) & 0xFF);
        frame[5] = (byte) (((length & 7) << 5) | 0x1F);
        frame[6] = (byte) 0xFC;
        System.arraycopy(raw, offset, frame, 7, rawLength);
        return frame;
    }
}
