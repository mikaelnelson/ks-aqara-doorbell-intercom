# Aqara Doorbell Intercom

A [Kiosk Satellite](https://kiosksatellite.com) plugin that turns a wall panel into an intercom for an Aqara video doorbell. When someone presses the button, the panel rings and shows the doorbell's live video. You can listen in, and you can talk to the door.

Video and talking go straight to the doorbell on your own network, over the doorbell's **RTSP LAN Preview**: no go2rtc, Scrypted, cloud or Aqara hub in between. The doorbell does not tell the local network when its button is pressed, so the press comes from Home Assistant: you pick the entity that turns on, such as the doorbell sensor that Matter or HomeKit gives you.

It is a fork of [Reolink Doorbell Intercom](https://github.com/patrick11994/ks-reolink-doorbell-intercom) by patrick11994, with the Reolink protocols replaced by the Aqara doorbell's own local ones. The call screen, the cards, the chime and everything around them are patrick11994's work.

*Not affiliated with or endorsed by Aqara, Reolink or the Kiosk Satellite project. Aqara is a trademark of its owner.*

## Features

- **Rings from Home Assistant.** The plugin follows the entity you choose and rings on each press: it wakes the screen, closes the screensaver, plays a soft chime and opens a full-screen call screen.
- **Live video.** H.264 straight from the doorbell's RTSP server, decoded in hardware. Pick the doorbell's full, lighter or lightest stream, or any RTSP address, such as a go2rtc rebroadcast.
- **Listen, then answer.**
  - **Speaker** plays the sound at the door, with a volume slider on screen, since most panels have no volume buttons.
  - **Answer** opens the microphone so you can talk to the door, over the doorbell's local talk session, the way the Aqara Home app talks over RTSP LAN Preview.
  - During a call, **Microphone** and **Speaker** turn each side on and off, and **End call** hangs up.
- **Closes by itself** when nobody answers. A ring around **Hang up** shows the time left. A touch starts the time over, and Speaker or Answer stop it.
- **Open it any time** to look outside. Add the **Open** action to the kiosk menu, a gesture or Home Assistant. Opened by hand, it stays open until you close it.
- **Quick actions on the call screen.** Cards above the call buttons, styled like Home Assistant's tiles or as round buttons, that run an action you pick and can show the live state of a Home Assistant entity, such as a lock.
- **Your own call buttons**, **pause the music** during a call, **push to talk**, and the rest of the Reolink plugin's call screen.
- **Check button** on the settings page. It tests the ring entity, the RTSP login, video, whether this device can play it, and the talk session, and says what to fix.

## Requirements

| | |
|---|---|
| **Doorbell** | An Aqara video doorbell with **RTSP LAN Preview**. Written for the **Aqara Video Doorbell G410**; the local talk protocol comes from the G400. |
| **Power** | The doorbell must be **wired**. On batteries it offers no RTSP and no local talk: everything goes through Aqara's cloud. |
| **On the doorbell** | **RTSP LAN Preview** turned on: in the Aqara Home app, open the doorbell, then **More Settings > RTSP LAN Preview**. Note the username and password it shows. |
| **The press** | A Home Assistant entity that turns on when the button is pressed: for example the doorbell's Matter or HomeKit doorbell sensor, or an automation-driven `input_boolean`. Kiosk Satellite must be connected to Home Assistant (**Settings > Home Assistant**). |
| **Panel** | Kiosk Satellite **2026.10.42** or newer, Android 8.0 or newer, with a microphone and a speaker. Echo Show devices running Kiosk Satellite work too. |

**On a device without a screen**, such as an Echo Dot running Kiosk Satellite, the plugin plays only the chime on a press: no call screen, video or talking. **Check** tests only the ring entity there.

## Installation

### Community Plugins (Recommended)

Aqara Doorbell Intercom is listed in [Community Plugins](https://kiosksatellite.com/plugins/). Use the button below to open it in your Kiosk Satellite and install it.

[![Install in Kiosk Satellite](https://kiosksatellite.com/img/badges/plugin-add.svg)](https://kiosksatellite.com/redirect/plugin/?repository=mikaelnelson/ks-aqara-doorbell-intercom)

Or search for `Aqara Doorbell Intercom` in **Settings > Plugin Manager > Browse plugins** in Kiosk Satellite.

### Manual

1. Open **Settings > Plugin Manager** in Kiosk Satellite and turn on **Enable Plugins**.
2. Choose **Add plugin**, paste `https://github.com/mikaelnelson/ks-aqara-doorbell-intercom` and choose **Preview**.
3. Review the plugin and choose **Trust and install**.

## Setup

1. In the Aqara Home app, turn on **RTSP LAN Preview** for the doorbell and note its username and password. Give the doorbell a fixed address in your router.
2. Enable the plugin, and fill in **Doorbell address**, **RTSP username** and **RTSP password**.
3. Choose the **Ring entity**: the Home Assistant entity that turns on when someone presses the doorbell.
4. Press **Check**. It should say that the ring entity, video and talking all work. If not, it tells you what to change.
5. Optional: under **Actions**, open **Open** and turn on **Show in kiosk menu**, to look outside from the menu.
6. Optional: under **Call buttons** and **Cards**, add the buttons and states you want on the call screen.

## Settings

| Group | Setting | What it does | Default |
|---|---|---|---|
| Doorbell | **Doorbell address** | IP address or hostname of the doorbell | |
| Doorbell | **RTSP username** / **RTSP password** | The login RTSP LAN Preview shows in the Aqara Home app. The password is stored as a masked secret. | |
| Doorbell | **Ring entity** | The Home Assistant entity that says the doorbell was pressed. See [What counts as a press](#what-counts-as-a-press). | none |
| Doorbell | **Name** | Shown at the top of the call screen. Empty shows *Front door*. | empty |
| Doorbell | **Check the doorbell** | Tests the ring entity, video, this device's decoder and talking | |
| Ringing | **Ring on this device** | Off: a press plays no chime, does not wake the screen and does not open the call screen here; Last ring and the *Doorbell pressed* trigger still follow presses. Also a switch in Home Assistant. | on |
| Ringing | **Play a chime**, **Chime volume**, **Chime sound** | The ding-dong on a press, how loud it is (5 to 100), and which Android volume it follows | on, 40, Notifications |
| Ringing | **Pause music** | *Off*, *At the ring* or *At Speaker or Answer* | Off |
| Ringing | **Wake the screen**, **Restore the screen** | Turns the screen on at a ring, and back off or to the screensaver afterwards | on, When not answered |
| Ringing | **Start with the speaker on** | A ring opens the call with the door's sound on and your microphone off | off |
| Ringing | **Close the viewer after**, **End a call after** | How long an unanswered ring and a call may last | 1 minute, 10 minutes |
| Video and audio | **Video** | *ch2* (lighter), *ch1* (the full picture), *ch3* (the lightest) or *Custom URL* | ch2 |
| Video and audio | **Stream URL** | With *Custom URL*: any `rtsp://` address, such as a go2rtc or Scrypted rebroadcast of the doorbell. Without a login in it, the RTSP username and password are used. | |
| Video and audio | **Call volume** | How loud the doorbell plays on the panel. The slider on the call screen changes it too. | 70 |
| Video and audio | **Talk mode** | *Push to talk* sends your voice only while you hold the microphone button. *Hands free* sends it for the whole call, but the doorbell mutes its own sound while it receives your voice, so you then do not hear the door. | Push to talk |
| Video and audio | **Voice Boost** | Raises your voice automatically before it goes to the door, as the Aqara Home app does: the doorbell plays it as loud as it arrives | on |
| Video and audio | **Language** | Automatic (the panel's Android language), or one of the [translations](#translations) | Automatic |
| Call screen | **Call buttons**, **Cards**, **Landscape column** | See [Call buttons](#call-buttons) and [Cards](#cards) | |
| Advanced | **Microphone**, **Microphone sample rate**, **Android call mode** | Which Android microphone source and rate, and call mode for echo cancelling | Automatic, Automatic, on |
| Advanced | **RTSP port**, **Talk control port**, **Talk audio port** | Only if the doorbell uses other ports than the usual ones | 8554, 54324, 54323 |

**Actions:**

| Action | What it does | Dashboard link |
|---|---|---|
| **Open** | Opens the call screen without a ring | `ks://plugin/aqara-doorbell/show` |
| **Test ring** | Does what a real press does | `ks://plugin/aqara-doorbell/testRing` |
| **Close** | Closes the call screen | `ks://plugin/aqara-doorbell/dismiss` |

### What counts as a press

Kiosk Satellite sends the ring entity's current state when the plugin starts and again whenever it reconnects to Home Assistant, so the plugin only rings on a real change:

- **A binary sensor or input boolean** (or anything else with `on` and `off`): the change from `off` to `on`. The first state after the plugin starts, and `unavailable` or `unknown` turning `on`, never ring.
- **An event entity** (`event.*`): a new event timestamp. The one already there when the plugin starts, and the old one coming back after `unavailable`, never ring.
- **Debounce:** a second press within 5 seconds of the last one is ignored. A press while the call screen is already open starts its close timer over and fires *Doorbell pressed*, but does not chime again.

### In Home Assistant

With Kiosk Satellite's ESPHome connection, each panel shows these next to its other entities in Home Assistant:

| Entity | Type |
|---|---|
| **Ring on this device** | Switch. Off: the panel stays dark and silent on a press |
| **Play a chime**, **Wake the screen** | Switches |
| **Chime volume** | Number, 5 to 100 |
| **Last ring** | When the doorbell last rang, also while ringing is off |
| **Ring entity** | Whether Home Assistant sends the ring entity: *connected*, *connecting* or *ring entity unavailable* |

**Triggers**, for Gestures: **Doorbell pressed**, **Call screen opened**, **Call screen closed**, **Answered** and **Missed ring**.

### Call buttons

The list starts with the call screen's own three buttons: **Answer / Microphone** (Answer while it rings, the microphone in a call), **Speaker** and **Hang up / End call**. Move them to put them in another order, and press **Add button** for one of your own, with these fields:

| Field | What it does |
|---|---|
| **Label** | Shown below the button |
| **Icon** | Any Material Design icon. Empty follows the State, if there is one. |
| **State** | A Home Assistant entity, such as `lock.front_door` or `cover.gate`. Optional: the button then takes its state's colour, as cards do (below), and its own colour while the state has none. |
| **Action** | What a tap does, picked with the same chooser as Gestures |
| **Button colour** | The button's colour |
| **Show** | *Always*, *While ringing* or *In a call* (which counts listening with Speaker too) |
| **Prevent accidental taps** | The action needs more than a tap, for a door or a gate. **Confirm style** picks how: *Hold to run* (hold the button for a moment), *Ask to confirm* (a question with Cancel and Run, which guests understand at once; **Question** sets its text, such as *Open the gate?*) or *Double tap* (tap it twice) |

Leave out Answer and Speaker for a screen that only shows who is at the door. Without Hang up, a small close button shows in the top corner instead, with the countdown of **Close the viewer after** around it. When there are more buttons than fit, they get smaller first; only then does their row (or, in landscape, their part of the column) scroll.

### Cards

Each card has these fields. It needs an action, an entity or both.

| Field | What it does |
|---|---|
| **Label** | The card's name. Empty uses the entity's name. |
| **Icon** | Any Material Design icon. Empty follows the entity and its state, the way Home Assistant shows it. |
| **State** | A Home Assistant entity whose live state the card shows, such as `light.porch`, `lock.front_door` or `alarm_control_panel.home`. Optional. |
| **Action** | What a tap does, picked with the same chooser as Gestures: a Home Assistant service, script or automation, a dashboard view, and the rest. Optional: without one, the card only shows the state. |
| **Prevent accidental taps** | The action needs more than a tap, for a door or a gate. **Confirm style** picks how: *Hold to run* (hold the card for a moment), *Ask to confirm* (a question with Cancel and Run, which guests understand at once; **Question** sets its text, such as *Open the gate?*) or *Double tap* (tap it twice) |
| **Style** | *Tile* shows the label and the state. *Button* is round, like the call buttons, with the label below it. |
| **Colour** | *Follow the state* (below), or *Fixed colour* with a colour you pick |
| **Show** | *Always*, *While ringing* or *In a call* (which counts listening with Speaker too) |

The card's colour follows the state the way Home Assistant does: a light that is on is amber, a locked lock or an armed alarm green, an unlocked lock or a triggered alarm red, and a state that is changing orange. An entity that Home Assistant does not have, or that is unreachable, shows dimmed as *Unavailable*, never as off. In portrait the cards sit above the call buttons, tiles two to a row and Button-style cards after them; more than fit scroll, so the picture keeps its size. In landscape they go above the call buttons too when the screen is tall enough, which gives the picture more room, and get their own column on the left otherwise. On a small, nearly square screen, such as an NSPanel Pro, the picture fills the screen and the cards become a row of round buttons: an active state fills the button, an inactive one is a ring. During a call there, all controls fade out a second after you answer, as in a video call app; tap the screen to bring them back.

## Good to know

- **The door is silent while you talk.** The doorbell mutes its own sound while it receives your voice, so the plugin defaults to *Push to talk* and opens the voice session only while you hold the button: let go and you hear the door again.
- **The picture can take a few seconds to appear when connecting straight to the doorbell.** The doorbell sends a full picture every 2 seconds on ch2, but for the first seconds of a new connection its RTSP server drops parts of those large frames, so the first whole one can come 5 to 8 seconds in, longer while other viewers connect too. A rebroadcast that keeps one connection to the doorbell open, such as Scrypted's or go2rtc's, avoids this: set **Video** to *Custom URL* and paste its RTSP address. The picture then shows at once, and talking still goes straight to the doorbell.
- **Only one voice session at a time.** The doorbell takes one talk session at once. While the Aqara Home app talks to the door, the panel cannot, and the other way round. The plugin opens talk only while the microphone is on, so the doorbell's own sounds play the rest of the time.
- **Echo.** The doorbell's sound plays as call audio, in Android's call mode on the loudspeaker, with Android's echo canceller on the microphone where the device has one. If a visitor hears themselves in *Hands free*, set **Microphone** to *Voice communication* or turn the **Call volume** down.
- **The wake word** pauses during a call, so the door cannot trigger the assistant.
- **Cards follow their entities only while the call screen is open**, through Kiosk Satellite's own Home Assistant connection, so the plugin never sees your Home Assistant address or token.

## Privacy and security

- **Nothing leaves your network.** The plugin connects only to the doorbell: RTSP on 8554 for video and sound, and the local talk session on 54324 (TCP) and 54323 (UDP), or the ports set under Advanced. With *Custom URL*, it connects to that address instead for video. It has no analytics and contacts no other service. The ring entity and the cards go through Kiosk Satellite's own Home Assistant connection.
- **The RTSP password** is stored as a Kiosk Satellite secret setting. Plugin Manager and Remote Admin mask it.
- **The connections are not encrypted.** The doorbell's local protocols are not, so keep the doorbell and the panel on a trusted network.
- **The microphone** is only on during a call, and every call ends after **End a call after**. Nothing is recorded or stored.
- **The plugin runs inside Kiosk Satellite** with its permissions, like every plugin. Review the code before you trust it.

## Troubleshooting

| What you see | What to check |
|---|---|
| **Check** says to choose a Ring entity, or that Home Assistant sent nothing | Pick the entity, and check Kiosk Satellite's Home Assistant connection |
| **Check** says the ring entity is unavailable | The doorbell's link to Home Assistant (Matter, HomeKit), or the entity's name |
| **Check** says it cannot reach the doorbell | The address, and that the panel and the doorbell are on the same network |
| **Check** says the RTSP username or password is refused | Use the ones RTSP LAN Preview shows in the Aqara Home app. They change when RTSP LAN Preview is turned off and on. |
| **Check** says video does not work | Turn on RTSP LAN Preview, and make sure the doorbell is wired: on batteries it has no RTSP |
| **Check** says this device cannot play ch1 | Set **Video** to *ch2* or *ch3* |
| **Check** says the doorbell did not accept a voice session | Close any live view with talking in the Aqara Home app, and press Check again |
| The panel does not ring | Look at the **Ring entity** reading and Kiosk Satellite's **Logs** (*ring: …*). The entity must go from `off` to `on` |
| The door does not hear you | Try another source under **Microphone**, and check that Kiosk Satellite has the microphone permission |
| The door hears you too quietly | Keep **Voice Boost** on, and try another source under **Microphone** |
| The door hears your voice distorted | Turn off **Voice Boost** |
| The door hears noise instead of your voice | Try another **Microphone sample rate** |
| The picture stays black, but sound works | Set **Video** to a lighter stream. The Logs' *video decoder:* lines say where decoding failed. |

## Translations

The call screen, the messages, the readings and the Check button's results can be translated, and more languages are welcome.

<!-- translations -->

| Language | Translated | Out of date | File |
| --- | --- | --- | --- |
| Nederlands | 80% (72 of 90) | – | [`nl.properties`](https://github.com/mikaelnelson/ks-aqara-doorbell-intercom/blob/main/assets/i18n/nl.properties) |
| Português (Brasil) | 74% (67 of 90) | – | [`pt-BR.properties`](https://github.com/mikaelnelson/ks-aqara-doorbell-intercom/blob/main/assets/i18n/pt-BR.properties) |
| Deutsch | 43% (39 of 90) | – | [`de.properties`](https://github.com/mikaelnelson/ks-aqara-doorbell-intercom/blob/main/assets/i18n/de.properties) |
| Français | 74% (67 of 90) | – | [`fr.properties`](https://github.com/mikaelnelson/ks-aqara-doorbell-intercom/blob/main/assets/i18n/fr.properties) |
| Hrvatski | 68% (62 of 90) | – | [`hr.properties`](https://github.com/mikaelnelson/ks-aqara-doorbell-intercom/blob/main/assets/i18n/hr.properties) |
| Italiano | 68% (62 of 90) | – | [`it.properties`](https://github.com/mikaelnelson/ks-aqara-doorbell-intercom/blob/main/assets/i18n/it.properties) |
| Polski | 74% (67 of 90) | – | [`pl.properties`](https://github.com/mikaelnelson/ks-aqara-doorbell-intercom/blob/main/assets/i18n/pl.properties) |
| Español | 74% (67 of 90) | – | [`es.properties`](https://github.com/mikaelnelson/ks-aqara-doorbell-intercom/blob/main/assets/i18n/es.properties) |
| 中文（中国大陆） | 74% (67 of 90) | – | [`zh-CN.properties`](https://github.com/mikaelnelson/ks-aqara-doorbell-intercom/blob/main/assets/i18n/zh-CN.properties) |

<!-- /translations -->

**The easiest way is the [translation page](https://mikaelnelson.github.io/ks-aqara-doorbell-intercom/translate.html).** Pick a language, or start a new one, and translate the texts in your browser: it shows what each text is for, what still needs work, and warns when a `{placeholder}` goes missing. When you're done, it copies the result for a translation issue, or saves it as a file. Nothing is uploaded until you post the issue.

You can also edit a file by hand. **To improve a language** in the table: open its file. Each line starting with `# TODO` still needs work: a missing text (remove `# TODO `, then translate after the `=`), or a text whose English changed (fix the line below it, then remove the `# TODO update` line).

**To add a language:** copy [`en.properties`](assets/i18n/en.properties) to a file named after the language code, such as `de.properties` for German, and translate everything after each `=`.

Either way, keep the words in braces, such as `{name}`, exactly as they are: the plugin fills them in. Then [open a translation issue](https://github.com/mikaelnelson/ks-aqara-doorbell-intercom/issues/new?template=translation.yml) with the file attached. GitHub does not accept `.properties` files, so rename it to `.txt` first, such as `de.properties.txt`. The translation comes in the next release.

Texts a translation leaves out show in English. With **Language** on *Automatic*, the plugin follows the panel's Android language: a file for the language and region first (`pt-BR`), then the language (`pt`), then English. The settings page itself stays in English: Kiosk Satellite shows plugin settings as they are written.

## Building

You need JDK 17 or newer, Python 3 and an Android SDK with `platforms;android-35` and `build-tools;35.0.0`. Set `JAVA_HOME` and `ANDROID_HOME`.

```sh
python3 tools/test.py     # unit tests, with a fake doorbell
python3 tools/build.py    # dist/aqara-doorbell-<version>.zip
```

To test a local build, install the ZIP through **Plugin Manager > Developer Tools > Install from ZIP**.

Releases are immutable, so a release is never published by hand. The GitHub Actions workflow builds it from the tag and publishes it last:

1. Create a draft release with its notes: `gh release create vX.Y.Z --draft --target main --notes-file notes.md`
2. Push the tag: `git tag vX.Y.Z && git push origin vX.Y.Z`
3. The workflow tests, builds with the tag as the version, attaches the files to the draft and publishes it.

## Credits

- The plugin itself: [Reolink Doorbell Intercom](https://github.com/patrick11994/ks-reolink-doorbell-intercom) by patrick11994 (Apache-2.0), which this project forks.
- Plugin SDK, template and build tools: [Kiosk Satellite plugin template](https://github.com/jxlarrea/kiosk-satellite-plugins) (Apache-2.0).
- The Aqara doorbell's local talk protocol was learned from [aqara-doorbell](https://github.com/absent42/aqara-doorbell) by absent42 (MIT), which reverse-engineered it from the Aqara Home app. The plugin reimplements it in Java and copies no code.

## License

[Apache-2.0](LICENSE). See [NOTICE](NOTICE).
