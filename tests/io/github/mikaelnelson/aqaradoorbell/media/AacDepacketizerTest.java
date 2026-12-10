package io.github.mikaelnelson.aqaradoorbell.media;

import java.util.ArrayList;
import java.util.List;

/** RFC 3640 AAC-hbr packets, with and without the ADTS headers the Aqara doorbell puts inside them. */
public final class AacDepacketizerTest {
    public static void main(String[] args) {
        byte[] raw1 = {0x21, 0x10, 0x05, 0x00};
        byte[] raw2 = {0x21, 0x10, 0x07, 0x01, 0x02};
        // Plain RFC 3640: two units, passed through as they are.
        List<byte[]> out = run(packet(raw1, raw2));
        check(out.size() == 2 && same(out.get(0), raw1) && same(out.get(1), raw2), "plain units pass through");
        // The doorbell: each unit is an ADTS frame; the decoder must get it without its 7-byte header.
        out = run(packet(adts(raw1), adts(raw2)));
        check(out.size() == 2 && same(out.get(0), raw1) && same(out.get(1), raw2), "ADTS headers stripped");
        // A real first bytes of a doorbell frame: fff16040 ... with the frame length in the header.
        byte[] doorbell = adts(new byte[246]);
        check((doorbell[0] & 0xFF) == 0xFF && (doorbell[1] & 0xFF) == 0xF1 && (doorbell[2] & 0xFF) == 0x60, "ADTS header as the doorbell sends it");
        out = run(packet(doorbell));
        check(out.size() == 1 && out.get(0).length == 246, "one 246-byte frame");
        // A header claiming more than the unit holds is left alone.
        byte[] broken = adts(raw1);
        broken[4] = (byte) 0xFF;
        out = run(packet(broken));
        check(out.size() == 1 && out.get(0).length == broken.length, "broken ADTS left as it is");
        System.out.println("AacDepacketizerTest passed");
    }

    /** An LC, 16 kHz, mono ADTS frame around raw, as the doorbell sends it. */
    static byte[] adts(byte[] raw) {
        int length = raw.length + 7;
        byte[] f = new byte[length];
        f[0] = (byte) 0xFF;
        f[1] = (byte) 0xF1;
        f[2] = (byte) 0x60;  // LC, 16 kHz
        f[3] = (byte) (0x40 | ((length >> 11) & 0x03));  // mono
        f[4] = (byte) (length >> 3);
        f[5] = (byte) (((length & 0x07) << 5) | 0x1F);
        f[6] = (byte) 0xFC;
        System.arraycopy(raw, 0, f, 7, raw.length);
        return f;
    }

    static byte[] packet(byte[]... units) {
        int size = 12 + 2 + 2 * units.length;
        for (byte[] u : units) size += u.length;
        byte[] p = new byte[size];
        p[0] = (byte) 0x80;
        p[1] = 97;
        int bits = 16 * units.length;
        p[12] = (byte) (bits >> 8);
        p[13] = (byte) bits;
        int at = 14;
        for (byte[] u : units) {
            int h = u.length << 3;  // 13-bit size, 3-bit index 0
            p[at++] = (byte) (h >> 8);
            p[at++] = (byte) h;
        }
        for (byte[] u : units) {
            System.arraycopy(u, 0, p, at, u.length);
            at += u.length;
        }
        return p;
    }

    static List<byte[]> run(byte[] packet) {
        List<byte[]> out = new ArrayList<>();
        new AacDepacketizer((frame, ts) -> out.add(frame), 13, 3).onRtp(packet, 0, packet.length);
        return out;
    }

    static boolean same(byte[] a, byte[] b) {
        return java.util.Arrays.equals(a, b);
    }

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }
}
