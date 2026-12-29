# Kireii Launcher ✿

A cute sakura home screen for keypad phones, made for flip phones like the
**Kyocera KY-42C**. Everything works with the arrows, OK, Back and the soft
keys, no touchscreen needed.

> **A personal project.** I made this launcher for myself and thought I'd share
> it with whoever wants it. It wasn't made with the public in mind, so it follows
> my own taste and my own phones.
>
> **Based on S60 Launcher.** Kireii is built on
> [S60 Launcher](https://github.com/4kw4kw4k/s60-launcher) by
> [4kw4kw4k](https://github.com/4kw4kw4k)
> ([u/Zeitgeist1013](https://www.reddit.com/user/Zeitgeist1013/) on Reddit),
> released under the MIT licence. A big thank you for the original and the huge
> inspiration! 🌸
>
> **Important:** Claude was used for this project.
>
> It was tested on the Kyocera KY-42C and the emporia V188 LTE (TOUCHsmart.3), so
> bugs can occur.

<p>
  <img src="docs/screenshots/home.png" alt="Home screen by day" width="240">
  <img src="docs/screenshots/night.png" alt="Home screen by night" width="240">
  <img src="docs/screenshots/apps.png" alt="App menu" width="240">
</p>

**[Overview](#overview)** · **[Compared to the stock launcher](#compared-to-the-stock-launcher)** · **[Installation](#installation)** · **[Good to know](#good-to-know)**

## Overview

**Home screen**
- Pixel sakura theme for day and night, which can switch by itself
- **Animated background:** cherry blossom petals drift over the home screen 🌸 You can
  also choose twinkling stars or floating hearts, or turn it off. It rests when you
  don't press any keys, to save battery
- Matching icons for all apps in soft pinks or lilac
- **Quick buttons** to turn the microphone, location, Wi-Fi, Bluetooth and more
  on and off right from the home screen, without searching through menus
- **Your own keys:** press a key on the phone, Kireii detects it, and you choose
  what it does, for example open an app, change the volume or switch to silent
- Favourites as icons or names, and weather
- Widgets: next alarm, calendar (week or month), notes and to-dos

**Notification drawer**
- Brightness, volume, quick buttons and all notifications in one place
- Delete single notifications or all at once

**Notes, to-dos and calendar**
- Built into the launcher, no extra apps needed
- Calendar entries with details and reminders, once or repeating, for example birthdays
- Search, and delete several at once
- Choose which to-dos show on the home screen
- Automatic copies in `Documents/Kireii Launcher`, optionally locked with a
  password (AES-256), and a restore option

**Outside screen (Kyocera KY-42C)**
- A big clock with the date and a cute face or scene when the phone is closed
- 28 designs, plus your own texts left and right of the time

<img src="docs/screenshots/outside-screen.png" alt="Designs for the outside screen" width="720">

**Small joys**
- Nearly 300 old-school Japanese emojis and decorations to insert in notes,
  to-dos and calendar entries
- Magical opening and closing sounds, and short melodies for notifications
- Five magical ringtones and six vibrations, from a tiny tick to strong
- One clear menu for what happens on loud, vibrate and silent
- A volume for each sound, and your own sound files if you like
- A welcome page to start with, and a What's new page

**Nice extras**
- Search for apps and for settings by typing
- Hide apps you don't use
- Save and load all launcher settings

<p>
  <img src="docs/screenshots/notifications.png" alt="Notifications" width="240">
  <img src="docs/screenshots/calendar.png" alt="Calendar" width="240">
  <img src="docs/screenshots/todo.png" alt="To-do list" width="240">
</p>
<p>
  <img src="docs/screenshots/library.png" alt="Library for the outside screen" width="240">
  <img src="docs/screenshots/emojis.png" alt="Decorations" width="240">
  <img src="docs/screenshots/sounds.png" alt="Sounds" width="240">
</p>

The pictures were made in a simulated phone with example data.

## Compared to the stock launcher

Compared with the home screen that comes with the KY-42C.

### 🌸 New with Kireii

| | What you get |
|---|---|
| 🔔 **Notification drawer** | brightness, volume and quick buttons right next to your notifications |
| 🏠 **Home screen** | favourite apps, quick buttons, weather, next alarm, calendar, notes and to-dos |
| 🎨 **Look** | sakura theme for day and night, matching icons, icon packs, animated cherry blossom petals |
| 📱 **Apps** | search by typing, folders, your own order, hide apps, change icons |
| ⚙️ **Settings** | opens many hidden Android settings, search, save and load everything |
| ✅ **To-dos** | a to-do list, and you choose what shows on the home screen |
| 🌙 **Outside screen** | 28 cute faces and scenes, or your own text next to the time |

### 🌷 More than before

| | Stock launcher | Kireii Launcher |
|---|---|---|
| **Quick buttons** \* | limited options, only reachable with the function button | on the home screen and in the notification drawer: Wi-Fi, Bluetooth, airplane mode, mobile data, hotspot, flashlight, location, microphone, camera, loud / vibrate / silent, rotation, brightness, battery saver, open apps |
| **Phone keys** | 3 customize keys | detects many more keys, plus number and soft keys |
| **Outside clock** | normal | big, customizable with your own text or Japanese emojis |
| **Opening and closing sounds** | simple | cute and magical, each with its own volume |
| **Backup** | SD card | copies with a password, and restore |

<sub>\* Android doesn't let apps switch all of them directly, so some open the right settings screen instead.</sub>

### 🤍 In both

Calendar with reminders, notes, Japanese emojis, recently used apps, and deleting
single notifications.

The stock side comes from the
[KY-42C manual](https://www.docomo.ne.jp/binary/pdf/support/manual/KY-42C_J_syousai.pdf)
and from using the phone. Kyocera's own settings and calls keep working, and you can
switch back to the stock launcher at any time.

### The Android settings menu

The KY-42C hides most of Android's normal settings. In Kireii, open
**Android settings** in the app menu to reach many of them.

### Different from S60 Launcher

New are the sakura theme, notes, to-dos, calendar, outside screen, Japanese emojis, sounds,
search and backup. The retro themes, music panel, system gauges and mascot were
removed. If you like those, use the
[original](https://github.com/4kw4kw4k/s60-launcher).

## Installation

You need a computer, a USB cable and about 10 minutes.

### 1. Prepare the computer

1. Download Google's
   [platform-tools](https://developer.android.com/tools/releases/platform-tools)
   and unpack them. This contains `adb`.
2. Download the `.apk` file from the **Releases** page of this project and put
   it into the `platform-tools` folder.
3. Open a terminal in that folder.

The commands below are for Mac and Linux. On Windows, write `.\adb` instead of
`./adb`.

### 2. Prepare the phone

1. Open **Settings > About phone** and press OK on the **build number** seven
   times. This unlocks the developer options.
2. Open **Developer options** and turn on **USB debugging**.
3. Connect the phone, run `./adb devices`, and allow the connection on the
   phone. The list should then show your phone with the word `device`.

Some phones hide these menus. In that case copy the APK to the phone and open
it there. Kireii's app menu has an entry **Android settings** that can open
many hidden settings screens, including the developer options.

### 3. Install

```
./adb install -r KireiiLauncher_V1.0.1.apk
```

Press the Home key and choose Kireii Launcher. If nothing asks, open
**Kireii Settings > Phone and permissions > Default launcher**. If the phone keeps
asking, this sets it for good:

```
./adb shell cmd package set-home-activity kireii.launcher/.ui.HomeActivity
```

A new install starts with a finished look and a few example entries you can delete.
On Kyocera flip phones, three keys are already assigned.

If the KY-42C shows a cursor, hold function key III while Kireii is open to turn it
off. The phone remembers it.

### 4. Extra keys and notifications

These steps turn on the *Kireii helper*. It lets you assign the phone's keys
and shows notifications on phones that don't allow it otherwise. It cannot read
what is on the screen. The first command also lets the location button switch
location directly.

```
./adb shell pm grant kireii.launcher android.permission.WRITE_SECURE_SETTINGS
```

**Only on Android 13 or newer** (for example the emporia V188), also run:

```
./adb shell appops set kireii.launcher ACCESS_RESTRICTED_SETTINGS allow
```

Then open **Kireii Settings > Phone and permissions > Phone setup** on the phone
and choose **Turn on**.

### 5. Optional steps

Run only what you need.

| What it is for | Command |
|---|---|
| Let Kireii show your notifications in its notification drawer, if the phone's settings don't offer this | `./adb shell cmd notification allow_listener kireii.launcher/kireii.launcher.music.MediaNotificationListener` |
| Silent mode with the sound button | `./adb shell cmd notification allow_dnd kireii.launcher` |
| Brightness slider, notification melodies and ringtones | `./adb shell appops set kireii.launcher WRITE_SETTINGS allow` |
| Your own vibration for notifications (switches the phone's own one off) | `./adb shell settings put system notification_vibration_intensity 0` |
| Get the phone's own vibration back | `./adb shell settings delete system notification_vibration_intensity` |

Some phones refuse the first command. Notifications then still come through the
helper from step 4.

You can turn off USB debugging again when you are done. The same steps are in the
launcher under **Kireii Settings > About and help > Setup with a computer**.

### Updating

Install the new version with the same command as in step 3. Your notes, settings
and permissions stay.

## Good to know

- **Tested on** a Kyocera KY-42C (Android 10) and an emporia V188 LTE
  (TOUCHsmart.3, Android 14). It may work on other phones with Android 8 or newer.
- **Outside screen:** the cards only work on Kyocera phones with the same outside
  screen system as the KY-42C. No root needed.
- **Alarms:** the widget shows the next alarm. Many alarm apps don't tell Android
  about the others.
- **Text boxes** show plain symbols on the outside screen, no colour emojis.
- **Privacy:** no account, no ads, no tracking. Notes, to-dos and calendar entries
  are saved only on the phone and never sent to the internet. The
  launcher only goes online for the weather, from
  [Open-Meteo](https://open-meteo.com).
- **No guarantee:** you install it at your own risk.

## Build

`./build-apk.sh`, with JDK 17, Android SDK 34 and Kotlin 1.9.24. Set `JAVA_HOME`,
`ANDROID_HOME` and `KOTLINC` to your folders. An APK you build yourself has a
different signature, so it can't be installed over the one from Releases.

## Credits and licence

- Original: [S60 Launcher](https://github.com/4kw4kw4k/s60-launcher) by
  [4kw4kw4k](https://github.com/4kw4kw4k)
  ([u/Zeitgeist1013](https://www.reddit.com/user/Zeitgeist1013/) on Reddit)
- Claude was used for the changes in Kireii Launcher
- Weather data: [Open-Meteo](https://open-meteo.com),
  [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)
- More in [NOTICE.md](NOTICE.md)

Released under the [MIT licence](LICENSE). Not affiliated with Kyocera, NTT
DOCOMO, emporia or Nokia.
