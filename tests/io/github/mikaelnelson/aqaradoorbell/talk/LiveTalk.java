// SPDX-License-Identifier: Apache-2.0
package io.github.mikaelnelson.aqaradoorbell.talk;

/**
 * Manual check against a real doorbell (AQARA_HOST from the environment): opens the local voice session, keeps it
 * past a few heartbeats, and closes it. Sends silence only, through an encoder that makes empty frames, so nothing
 * plays at the door; it shows that the doorbell accepts the session and answers its heartbeats.
 */
public final class LiveTalk {
    public static void main(String[] args) throws Exception {
        String host = System.getenv("AQARA_HOST");
        long started = System.currentTimeMillis();
        System.out.println("probe: " + (AqaraTalk.probe(host, 54324) == null ? "accepted" : AqaraTalk.probe(host, 54324)));
        AqaraTalk talk = new AqaraTalk(host, 54324, 54323, () -> new AacEncoder() {
            @Override public void encode(short[] pcm, java.util.List<byte[]> out) { out.add(AacEncoder.adts(new byte[] {0x00, 0x00}, 0, 2)); }
            @Override public void release() {}
        }, s -> System.out.println((System.currentTimeMillis() - started) + " ms talk: " + s));
        talk.start();
        Thread.sleep(12_000);  // past two heartbeats
        System.out.println("after 12 s: " + talk.packetsSent() + " packets sent");
        talk.stop();
    }
}
