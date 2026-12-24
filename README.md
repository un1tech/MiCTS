# MiCTS Bubble

A fork of [MiCTS](https://github.com/parallelcc/MiCTS) by **parallelcc** that adds a floating bubble
and a few things that make the trigger easier to live with on a phone without root.

MiCTS triggers Google's Circle to Search on Android 9–16 by talking to the system voice interaction
service, so it works without root on devices where Google has Circle to Search enabled.

- Original project: <https://github.com/parallelcc/MiCTS>
- This fork: <https://github.com/un1tech/MiCTS>
- License: **GPL-3.0**, same as upstream. Copyright for the original code stays with parallelcc.
  See [LICENSE](LICENSE).

## What this fork changes

Everything upstream does still works (Quick Settings tile, launching the app, the optional LSPosed
module). On top of that:

1. **Floating bubble** — a small button that stays on top of other apps. One tap triggers Circle to
   Search. Drag it to move it (the position is remembered), long press to hide it. It is a
   foreground service, it does not take focus and does not swallow taps meant for the app under it.
   The ongoing notification has *Hide bubble* and *Diagnostics* actions.
   - **Look**: size (36–96 dp), opacity, colour and icon, all from the settings; it can snap to the
     nearest screen edge when you let go.
   - **Long press menu**: search, copy the text on the screen, translate it, read a QR code, open
     the settings, hide the bubble.
   - **Double tap**: choose what it does — nothing, Circle to Search, copy the text on the screen,
     translate, or read a QR code.
   - **Vibration** on touch can be turned off.
   - **Comes back by itself** after a reboot or an app update (BOOT_COMPLETED receiver), so it does
     not have to be switched on again.
   - **Hides inside chosen apps**: pick apps in the settings and the bubble steps aside there
     (needs the *Usage access* permission so the app can tell which app is in front).
2. **Arabic, complete** — every string is translated, with RTL support, next to the English ones.
3. **Specific failure messages** — instead of "Trigger failed!" the app says which prerequisite is
   missing: Google app not installed or too old, Google not the default assistant, no system voice
   interaction service, battery restriction on Google, or Circle to Search disabled for the device.
4. **Diagnostics screen** — checks each prerequisite, shows the result of the last attempt and opens
   the matching settings page with a *Fix* button.
5. **Home screen shortcut and 1×1 widget** — both trigger Circle to Search with one tap.
6. **Reading the screen on the device** — long press the bubble → *Copy the text on the screen* /
   *Translate* / *Read a QR code*. The app takes one picture of the screen with the system screen
   capture permission, you drag the area to read, and ML Kit's bundled models read the text or the
   code on the phone. Nothing is uploaded and it works with no network. Both the Latin and the
   Arabic text models are included.
7. **Choice of search engine** — the *Search* action (and the double tap action, if set to it) uses
   Google, Bing, Yandex or ChatGPT, chosen in the settings. Each search is added to a local history
   that the settings show and can clear. *Search* searches the text on the clipboard; with an empty
   clipboard it just opens the engine.
8. **Own identity** — applicationId `com.un1tech.mictsbubble`, its own name and icon, so it installs
   next to upstream MiCTS without clashing.
9. **Automation intents** — Tasker, MacroDroid, shell and anything else that can send a broadcast or
   start an activity can trigger it (see below).

Not included: root-only features. The upstream LSPosed module code is still in the tree and still
builds, but this fork is meant to be used without root, and the bubble, widget, shortcut and intents
all use the same no-root trigger path the upstream app uses.

## Install

1. Install the latest **Google** app and set it as the **default assistant app**
   (Settings → Apps → Default apps → Digital assistant app).
2. Install the APK from this repo's build (see *Build* below).
3. Open the app once — it triggers Circle to Search. If a message appears, open **Diagnostics** and
   follow it.
4. For the bubble: open **Settings** (long press the app icon → Settings, or the notification) →
   **Floating bubble** → turn it on and allow **Display over other apps**.
5. Add the widget: long press the home screen → Widgets → MiCTS Bubble → drag the 1×1 widget.

If the trigger says Circle to Search is not enabled for the device, update the Google app. On some
devices Google only enables it for recognised hardware, which upstream solves with root plus the
*Device spoof* option — that is out of scope here.

## Automation

Trigger (broadcast):

```sh
adb shell am broadcast -a com.parallelc.micts.action.TRIGGER -p com.un1tech.mictsbubble
# optional delay in milliseconds
adb shell am broadcast -a com.parallelc.micts.action.TRIGGER -p com.un1tech.mictsbubble --el delay_ms 400
```

Trigger (activity, for tools that start an activity instead of a broadcast):

```sh
adb shell am start -a com.parallelc.micts.action.TRIGGER \
  -n com.un1tech.mictsbubble/com.parallelc.micts.ui.activity.TriggerActivity
```

Bubble:

```sh
adb shell am broadcast -a com.parallelc.micts.action.SHOW_BUBBLE   -p com.un1tech.mictsbubble
adb shell am broadcast -a com.parallelc.micts.action.HIDE_BUBBLE   -p com.un1tech.mictsbubble
adb shell am broadcast -a com.parallelc.micts.action.TOGGLE_BUBBLE -p com.un1tech.mictsbubble
```

- **Tasker**: System → *Send Intent*, Action `com.parallelc.micts.action.TRIGGER`,
  Package `com.un1tech.mictsbubble`, Target *Broadcast Receiver*.
- **MacroDroid**: *Send Intent* action with the same action and package.
- **Samsung Routines**: add the action *Open app* → MiCTS Bubble; opening the app triggers it.

## Build

The project builds with GitHub Actions (`.github/workflows/ci_build.yml`), which needs four
repository secrets to produce a signed APK:

| Secret | Value |
| --- | --- |
| `KEY_STORE` | base64 of the signing keystore (`base64 -w0 key.jks`) |
| `KEY_STORE_PASSWORD` | keystore password |
| `ALIAS` | key alias |
| `KEY_PASSWORD` | key password |

The keystore is never committed. Without the secrets the release APK builds unsigned, and the
workflow fails at the signature check.

Locally: `./gradlew :app:assembleMiCTSRelease` (needs JDK 17 and the Android SDK).

## Credits

- Original app and most of the trigger logic: [parallelcc/MiCTS](https://github.com/parallelcc/MiCTS)
  (GPL-3.0).
- Translations of the upstream languages are upstream's, from their Crowdin project.
