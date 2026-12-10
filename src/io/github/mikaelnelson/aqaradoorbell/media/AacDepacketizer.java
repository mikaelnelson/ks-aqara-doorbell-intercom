// SPDX-License-Identifier: Apache-2.0
package io.github.mikaelnelson.aqaradoorbell.media;

/**
 * RTP MPEG4-GENERIC AAC (RFC 3640, mode AAC-hbr) to raw AAC frames: a 16-bit AU-headers length, then one header per
 * frame (sizelength bits of size, indexlength bits of index), then the frames back to back.
 */
public final class AacDepacketizer {
    public interface Sink {
        void onAacFrame(byte[] frame, long rtpTimestamp);
    }

    private final Sink sink;
    private final int sizeLength;
    private final int indexLength;
    private final int samplesPerFrame = 1024;

    public AacDepacketizer(Sink sink, int sizeLength, int indexLength) {
        this.sink = sink;
        // The SDP comes from the network: a size field wider than 16 bits would let one packet claim a frame of gigabytes.
        boolean usable = sizeLength >= 1 && sizeLength <= 16 && indexLength >= 0 && indexLength <= 16;
        this.sizeLength = usable ? sizeLength : 13;
        this.indexLength = usable ? indexLength : 3;
    }

    public void onRtp(byte[] packet, int offset, int length) {
        if (length < 14) return;
        int csrc = packet[offset] & 0x0F;
        long ts = ((packet[offset + 4] & 0xFFL) << 24) | ((packet[offset + 5] & 0xFFL) << 16) | ((packet[offset + 6] & 0xFFL) << 8) | (packet[offset + 7] & 0xFFL);
        int at = offset + 12 + 4 * csrc;
        int end = offset + length;
        if (at + 2 > end) return;
        int headerBits = ((packet[at] & 0xFF) << 8) | (packet[at + 1] & 0xFF);
        at += 2;
        int headerBytes = (headerBits + 7) / 8;
        int headerStart = at;
        int data = at + headerBytes;
        if (data > end) return;
        int bitsPerHeader = sizeLength + indexLength;
        int count = bitsPerHeader == 0 ? 0 : headerBits / bitsPerHeader;
        for (int i = 0; i < count; i++) {
            int size = bits(packet, headerStart, i * bitsPerHeader, sizeLength);
            if (size <= 0 || size > end - data) return;
            emit(packet, data, size, ts + (long) i * samplesPerFrame);
            data += size;
        }
    }

    /**
     * One access unit to the sink as raw AAC. The Aqara doorbell, and rebroadcasts of it, put an ADTS header in front
     * of each frame inside the RTP payload, which RFC 3640 does not have; a decoder set up with the SDP's config reads
     * that header as AAC data and gives silence. Each ADTS frame in the unit goes out without its header.
     */
    private void emit(byte[] packet, int at, int size, long ts) {
        int end = at + size;
        int frames = 0;
        while (end - at >= 7 && (packet[at] & 0xFF) == 0xFF && (packet[at + 1] & 0xF6) == 0xF0) {
            int header = (packet[at + 1] & 0x01) != 0 ? 7 : 9;  // protection_absent: no CRC
            int length = ((packet[at + 3] & 0x03) << 11) | ((packet[at + 4] & 0xFF) << 3) | ((packet[at + 5] & 0xE0) >> 5);
            if (length <= header || length > end - at) break;  // not a whole ADTS frame: leave it as it is
            byte[] frame = new byte[length - header];
            System.arraycopy(packet, at + header, frame, 0, frame.length);
            sink.onAacFrame(frame, ts + (long) frames * samplesPerFrame);
            frames++;
            at += length;
        }
        if (at >= end) return;
        if (frames > 0) return;  // trailing bytes after ADTS frames are not a frame of their own
        byte[] frame = new byte[end - at];
        System.arraycopy(packet, at, frame, 0, frame.length);
        sink.onAacFrame(frame, ts);
    }

    private static int bits(byte[] buffer, int byteOffset, int bitOffset, int count) {
        int value = 0;
        for (int i = 0; i < count; i++) {
            int bit = bitOffset + i;
            value = (value << 1) | ((buffer[byteOffset + bit / 8] >> (7 - bit % 8)) & 1);
        }
        return value;
    }
}
