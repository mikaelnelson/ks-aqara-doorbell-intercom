// SPDX-License-Identifier: Apache-2.0
package io.github.mikaelnelson.aqaradoorbell;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Every choice the manifest offers must reach the plugin as its own setting. The plugin matches the option strings
 * themselves, so a reworded option would silently turn into the default ("End a call after: Off" into 10 minutes).
 * Option values are also what installed copies have stored: never rename one, add a new one instead.
 */
public final class SettingsTest {
    public static void main(String[] args) throws Exception {
        Map<String, Function<AqaraPlugin.Settings, Object>> parsed = new HashMap<>();
        parsed.put("chimeStream", s -> s.chimeStream);
        parsed.put("musicPause", s -> s.musicPause);
        parsed.put("restoreScreen", s -> s.restoreScreen);
        parsed.put("stream", s -> s.streamChoice);
        parsed.put("talkMode", s -> s.pushToTalk);
        parsed.put("microphone", s -> s.microphone);
        parsed.put("micRate", s -> s.micRate);
        parsed.put("language", s -> s.language);
        parsed.put("autoClose", s -> s.autoCloseMillis);
        parsed.put("maxCall", s -> s.maxCallMillis);
        parsed.put("landscapeColumn", s -> s.columnPosition);

        String manifest = new String(Files.readAllBytes(Paths.get(System.getProperty("aqara.assets", "assets"), "..", "kiosk-satellite-plugin.json")), StandardCharsets.UTF_8);
        Matcher select = Pattern.compile("\"key\": \"(\\w+)\", \"type\": \"select\".*?\"options\": \\[([^\\]]*)\\]").matcher(manifest);
        Set<String> seen = new HashSet<>();
        // Choices inside a list's rows: read through the list, with a row that has an action, a colour and Prevent accidental taps on.
        Map<String, Function<AqaraPlugin.Settings, Object>> callRow = new HashMap<>(), cardRow = new HashMap<>();
        callRow.put("button", s -> s.callButtons.isEmpty() ? "none" : s.callButtons.get(0).role);
        callRow.put("show", s -> s.callButtons.get(0).show);
        callRow.put("confirmStyle", s -> s.callButtons.get(0).confirm);
        cardRow.put("style", s -> s.cards.get(0).button);
        cardRow.put("colorMode", s -> s.cards.get(0).color);
        cardRow.put("show", s -> s.cards.get(0).show);
        cardRow.put("confirmStyle", s -> s.cards.get(0).confirm);
        int callStart = manifest.indexOf("\"key\": \"callButtons\""), cardStart = manifest.indexOf("\"key\": \"cards\"");
        int listsEnd = manifest.indexOf("\"key\": \"landscapeColumn\"");
        while (select.find()) {
            String key = select.group(1);
            int at = select.start();
            String list = at > callStart && at < cardStart ? "callButtons" : at > cardStart && at < listsEnd ? "cards" : null;
            if (list != null) {
                Function<AqaraPlugin.Settings, Object> field = (list.equals("cards") ? cardRow : callRow).get(key);
                if (field == null) throw new AssertionError(list + "." + key + " is a choice in the manifest that this test does not know: add it");
                Map<Object, String> values = new HashMap<>();
                Matcher option = Pattern.compile("\"([^\"]*)\"").matcher(select.group(2));
                while (option.find()) {
                    Map<String, Object> row = new HashMap<>();
                    row.put("action", Collections.singletonMap("type", "x"));
                    row.put("button", "Action");
                    row.put("color", "#2E7D32");
                    row.put("confirm", true);
                    row.put(key, option.group(1));
                    Object value = field.apply(new AqaraPlugin.Settings(Collections.<String, Object>singletonMap(list, Collections.singletonList(row))));
                    String other = values.put(value, option.group(1));
                    if (other != null) throw new AssertionError(list + "." + key + ": \"" + option.group(1) + "\" reads the same as \"" + other + "\"");
                }
                continue;
            }
            Function<AqaraPlugin.Settings, Object> field = parsed.get(key);
            if (field == null) throw new AssertionError(key + " is a choice in the manifest that this test does not know: add it");
            seen.add(key);
            Map<Object, String> values = new HashMap<>();
            Matcher option = Pattern.compile("\"([^\"]*)\"").matcher(select.group(2));
            while (option.find()) {
                Object value = field.apply(new AqaraPlugin.Settings(Collections.<String, Object>singletonMap(key, option.group(1))));
                String other = values.put(value, option.group(1));
                if (other != null) throw new AssertionError(key + ": \"" + option.group(1) + "\" reads the same as \"" + other + "\"");
            }
        }
        if (!seen.equals(parsed.keySet())) throw new AssertionError("not choices in the manifest: " + parsed.keySet() + " vs " + seen);

        // Video: the doorbell's own streams on the RTSP port with the RTSP login, ch2 unless set otherwise.
        Map<String, Object> values = new HashMap<>();
        values.put("host", "192.168.1.50");
        values.put("username", "user");
        values.put("password", "secret");
        AqaraPlugin.Stream stream = new AqaraPlugin.Settings(values).stream();
        check(stream.host + " " + stream.port + " " + stream.path + " " + stream.username + " " + stream.password, "192.168.1.50 8554 /ch2 user secret");
        values.put("stream", "ch1");
        check(new AqaraPlugin.Settings(values).stream().path, "/ch1");
        values.put("stream", "ch4");  // not an option: the default
        check(new AqaraPlugin.Settings(values).stream().path, "/ch2");
        values.put("rtspPort", "9554");
        check(new AqaraPlugin.Settings(values).stream().port, 9554);

        // Custom URL: its own address, port, path and login, else the RTSP login; not rtsp:// is no stream at all.
        values.put("stream", "Custom URL");
        values.put("streamUrl", " rtsp://go2rtc.local:8554/front_door?video=h264 ");
        stream = new AqaraPlugin.Settings(values).stream();
        check(stream.host + " " + stream.port + " " + stream.path + " " + stream.username + " " + stream.password, "go2rtc.local 8554 /front_door?video=h264 user secret");
        values.put("streamUrl", "rtsp://admin:p%40ss@10.0.0.2/live");
        stream = new AqaraPlugin.Settings(values).stream();
        check(stream.host + " " + stream.port + " " + stream.path + " " + stream.username + " " + stream.password, "10.0.0.2 554 /live admin p@ss");
        for (String wrong : new String[] {"", "http://10.0.0.2/live", "rtsp://", "not a url"}) {
            values.put("streamUrl", wrong);
            check(new AqaraPlugin.Settings(values).stream() == null, true);
        }

        // The ring entity, as chosen.
        check(new AqaraPlugin.Settings(Collections.<String, Object>singletonMap("ringEntity", " binary_sensor.front_door ")).ringEntity, "binary_sensor.front_door");
        check(new AqaraPlugin.Settings(new HashMap<>()).ringEntity, "");

        // Home Assistant controls: keys as Kiosk Satellite takes them (it refused "wakeScreen" on a panel), each a setting.
        for (Map.Entry<String, String> control : AqaraPlugin.CONTROLS.entrySet()) {
            check(control.getKey().matches("[a-z][a-z0-9_]{0,39}"), true);
            check(manifest.contains("\"key\": \"" + control.getValue() + "\""), true);
        }

        // Ring on this device: on unless switched off, so installs from before it keep ringing.
        check(new AqaraPlugin.Settings(new HashMap<>()).ring, true);

        // Ports: the usual ones by default, a whole number from 1 to 65535 when set, the usual one for anything else.
        AqaraPlugin.Settings usual = new AqaraPlugin.Settings(new HashMap<>());
        check(usual.rtspPort + " " + usual.talkControlPort + " " + usual.talkAudioPort, "8554 54324 54323");
        Map<String, Object> ports = new HashMap<>();
        ports.put("rtspPort", " 554 ");
        ports.put("talkControlPort", "0");
        ports.put("talkAudioPort", "port 54323");
        AqaraPlugin.Settings set = new AqaraPlugin.Settings(ports);
        check(set.rtspPort + " " + set.talkControlPort + " " + set.talkAudioPort, "554 54324 54323");
        check(AqaraPlugin.Settings.port(554.5, 554), 554);
        check(AqaraPlugin.Settings.port("8554", 554), 8554);
        check(AqaraPlugin.Settings.port("70000", 554), 554);
        check(AqaraPlugin.Settings.port(null, 554), 554);
        check(new AqaraPlugin.Settings(Collections.<String, Object>singletonMap("ring", false)).ring, false);

        System.out.println("SettingsTest passed (" + seen.size() + " choices)");
    }

    private static void check(Object actual, Object expected) {
        if (!expected.equals(actual)) throw new AssertionError("expected " + expected + " but got " + actual);
    }
}
