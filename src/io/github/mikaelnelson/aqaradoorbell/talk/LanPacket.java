// SPDX-License-Identifier: Apache-2.0
package io.github.mikaelnelson.aqaradoorbell.talk;

import java.io.DataInputStream;
import java.io.IOException;

/**
 * The Aqara doorbell's local talk control packet ("LmLocalPacket"), on TCP port 54324:
 * magic 0xFEEF, type (1 byte), payload length (2 bytes, big-endian), payload, CRC-16 (2 bytes, big-endian) over the
 * type, length and payload. START_VOICE, STOP_VOICE and HEARTBEAT carry the session's start time in epoch
 * milliseconds as 8 bytes; ACK carries one byte, 0 for success. The protocol knowledge comes from absent42's
 * aqara-doorbell (MIT), which read it from the Aqara Home app.
 */
public final class LanPacket {
    public static final int START_VOICE = 0, STOP_VOICE = 1, ACK = 2, HEARTBEAT = 3;
    static final int MAGIC = 0xFEEF;
    /** Nothing the doorbell sends is longer: a larger length is a broken stream, not a packet to wait for. */
    static final int MAX_PAYLOAD = 64;

    public final int type;
    public final long value;

    LanPacket(int type, long value) {
        this.type = type;
        this.value = value;
    }

    /** One packet for the wire. */
    public static byte[] build(int type, long value) {
        int length = type == ACK ? 1 : 8;
        byte[] packet = new byte[2 + 1 + 2 + length + 2];
        packet[0] = (byte) (MAGIC >> 8);
        packet[1] = (byte) MAGIC;
        packet[2] = (byte) type;
        packet[3] = (byte) (length >> 8);
        packet[4] = (byte) length;
        for (int i = 0; i < length; i++) packet[5 + i] = (byte) (value >>> (8 * (length - 1 - i)));
        int crc = crc16(packet, 2, 3 + length);
        packet[5 + length] = (byte) (crc >> 8);
        packet[6 + length] = (byte) crc;
        return packet;
    }

    /** Reads the next packet; a wrong magic, an oversized length or a bad CRC is an IOException. */
    public static LanPacket read(DataInputStream in) throws IOException {
        int magic = in.readUnsignedShort();
        if (magic != MAGIC) throw new IOException(String.format("not an Aqara talk packet (0x%04X)", magic));
        int type = in.readUnsignedByte();
        int length = in.readUnsignedShort();
        if (length > MAX_PAYLOAD) throw new IOException("talk packet too long: " + length);
        byte[] body = new byte[3 + length];
        body[0] = (byte) type;
        body[1] = (byte) (length >> 8);
        body[2] = (byte) length;
        in.readFully(body, 3, length);
        int crc = in.readUnsignedShort();
        if (crc != crc16(body, 0, body.length)) throw new IOException("talk packet with a bad checksum");
        long value = 0;
        for (int i = 0; i < length; i++) value = (value << 8) | (body[3 + i] & 0xFF);
        return new LanPacket(type, value);
    }

    /** Reflected polynomial 0x8408, initial value 0xFFFF, final XOR 0xFFFF, as the doorbell checks it. */
    static int crc16(byte[] data, int offset, int length) {
        int crc = 0xFFFF;
        for (int i = offset; i < offset + length; i++) {
            crc ^= data[i] & 0xFF;
            for (int bit = 0; bit < 8; bit++) crc = (crc & 1) != 0 ? (crc >>> 1) ^ 0x8408 : crc >>> 1;
        }
        return ~crc & 0xFFFF;
    }

    static String name(int type) {
        switch (type) {
            case START_VOICE: return "START_VOICE";
            case STOP_VOICE: return "STOP_VOICE";
            case ACK: return "ACK";
            case HEARTBEAT: return "HEARTBEAT";
            default: return "type " + type;
        }
    }
}
