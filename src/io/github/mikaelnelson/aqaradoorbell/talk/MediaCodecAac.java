// SPDX-License-Identifier: Apache-2.0
package io.github.mikaelnelson.aqaradoorbell.talk;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

/** Android's AAC encoder: AAC-LC, 16 kHz, mono, 32 kbit/s, wrapped in ADTS as the doorbell expects. */
public final class MediaCodecAac implements AacEncoder {
    private final MediaCodec codec;
    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
    private long presentationMicros;
    private byte[] raw = new byte[1024];

    public MediaCodecAac() throws IOException {
        MediaFormat format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 1);
        format.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        format.setInteger(MediaFormat.KEY_BIT_RATE, 32000);
        format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, FRAME_SAMPLES * 2);
        MediaCodec created = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        try {
            created.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            created.start();
        } catch (RuntimeException failed) {
            created.release();
            throw new IOException("the AAC encoder did not start: " + failed, failed);
        }
        codec = created;
    }

    @Override public void encode(short[] pcm, List<byte[]> out) throws IOException {
        try {
            int index = codec.dequeueInputBuffer(20_000);
            if (index >= 0) {
                ByteBuffer input = codec.getInputBuffer(index);
                input.clear();
                input.order(ByteOrder.nativeOrder()).asShortBuffer().put(pcm, 0, FRAME_SAMPLES);
                codec.queueInputBuffer(index, 0, FRAME_SAMPLES * 2, presentationMicros, 0);
                presentationMicros += FRAME_SAMPLES * 1_000_000L / RATE;
            }
            while (true) {
                int output = codec.dequeueOutputBuffer(info, 0);
                if (output < 0) return;  // nothing more yet, or a format change (no frame)
                if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && info.size > 0) {
                    ByteBuffer buffer = codec.getOutputBuffer(output);
                    if (raw.length < info.size) raw = new byte[info.size];
                    buffer.position(info.offset);
                    buffer.get(raw, 0, info.size);
                    out.add(AacEncoder.adts(raw, 0, info.size));
                }
                codec.releaseOutputBuffer(output, false);
            }
        } catch (IllegalStateException failed) {
            throw new IOException("the AAC encoder failed: " + failed, failed);
        }
    }

    @Override public void release() {
        try {
            codec.stop();
        } catch (RuntimeException ignored) {
            // Already stopped, or never got going.
        }
        codec.release();
    }
}
