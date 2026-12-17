<p align="center"><img src="docs/logo.png" alt="Voices of the Void Dual Screen" width="720"></p>

# Voices of the Void Dual Screen

A Voices of the Void launcher for the **AYN Thor** dual-screen handheld. The game runs on the top screen and a
custom control panel runs on the bottom screen: download knobs, coordinates, the map, base status and console macros.

This is a fork of [Winlator Ludashi](https://github.com/StevenMXZ/winlator-ludashi), a Windows-on-Android emulator,
used only as the engine underneath (Wine, FEX/Box64, DXVK, Turnip). None of Winlator's menus are shown. The app
does one thing: get Voices of the Void running well on the Thor.

> Unofficial fan project. Not affiliated with MrDrNose or EternityDev.

## You need your own copy of the game

**This repository and the app contain no game files.** Voices of the Void is made by MrDrNose. Get it from the
creator's page and support them there: **[mrdrnose.itch.io/votv](https://mrdrnose.itch.io/votv)**.

Unzip the game anywhere on the device (for example your Download folder). On first launch the app asks for file
access, finds the game folder (or lets you pick it), and reads the panel's art and fonts from your own copy.

## Install

Use [Obtainium](https://github.com/ImranR98/Obtainium) and add this repository's URL. Every push to `main`
publishes a new release (`thor-v5.0.N`), and Obtainium keeps it updated. You can also download the APK from
[Releases](../../releases).

The app uses Winlator Ludashi's package name with a different signature, so uninstall Winlator Ludashi first
(back up its containers if you use it).

## Using it

- **Home**: PLAY, SETTINGS, SAVE CRASH REPORT, CHANGE GAME FILES.
- **Settings**: only what affects the game: resolution, frame cap, graphics API (DX11 / DX12 / Vulkan),
  CPU translation (Stable / Balanced / Fast), GPU driver (import a Turnip `.zip`), audio, controller, performance
  overlay, bottom panel on/off, diagnostic log, and auto-fix crashes.
- **Auto-fix crashes**: after a crash, the next PLAY tries a safer setup, one step at a time. The order is CPU Stable,
  then Vulkan, then back to DX11, then the default driver, then 960x540. A crash inside the sound system
  switches audio to PulseAudio instead.
- **In game**: back asks before quitting. The bottom panel has tabs for DOWNLOAD, COORDS, MAP, BASE, KIT and GAME
  (credits, quit).
- **Controller**: works out of the box (VotV itself only reads keyboard and mouse). Settings has on/off, look speed
  and invert look.

  | Control | Action | Control | Action |
  |---|---|---|---|
  | Left stick | Move (WASD) | Right stick | Look / move cursor |
  | L3 (press left stick) | Sprint, toggles off when you stop | R3 | Zoom (X) |
  | RT | Left mouse: grab, use, click | LT | Right mouse: rotate held object |
  | A | Jump (Space) | B | Crouch (Ctrl) |
  | X | Interact (E) | Y | Flashlight (F) |
  | RB | Use equipment (Alt) | LB | Hand item (R), see below |
  | D-pad up / down | Scroll wheel / hotbar | D-pad left / right | Offhand (C) / Highlight nearby (G) |
  | Select | Pause (Esc) | Start | Inventory (Tab) |

  Dropping and putting items away (VotV a0.10 has no single drop key):
  - Item in your hand: tap LB to put it on the hotbar, hold LB to put it in the inventory, hold LB and press RT
    to throw it, or hold LB and hold LT, then let go of LT to set it down where you look.
  - In the inventory (Start): hold RT on the item, push the right stick until the item is off the inventory, and
    let go of RT to drop it.

  Buttons go by Android's names (A, B, X, Y), so with the Thor's "XBox Style" toggle on they match the Xbox
  positions.

  **Button prompts** (on with the controller): the game's hints name these buttons instead of keys, so
  "Grab - Press E" reads "Grab - Press X". This adds UE4SS (open source) and a small mod to your game folder;
  turning it off, or turning the controller off, removes them. Keys with no button keep their keyboard names, and
  the keybinds menu still shows keyboard keys. After a crash it switches itself off, like the game link.
- **Crash reports**: SAVE CRASH REPORT writes a zip with Unreal's logs to `Download/VotV-Thor`.

## Status

Early and in active testing on the Thor Max (Snapdragon 8 Gen 2). The game boots, and stability work is ongoing.
See [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) for how it's built.

## Building

`./gradlew assembleDebug` with Android SDK 35, NDK 29.0.14206865, CMake 3.22.1, `glslang-tools`, and the Rust target
`aarch64-linux-android`, after `git submodule update --init --recursive`. CI in
[`.github/workflows/thor-release.yml`](.github/workflows/thor-release.yml) does the same and fails if any game file
ends up in the APK.

## Credits

VotV Dual Screen is built on [Winlator Ludashi](https://github.com/StevenMXZ/winlator-ludashi) by StevenMXZ, and on everything it builds on:


  - **Original Winlator** by [brunodev85](https://github.com/brunodev85/winlator)
  - **Original Winlator Bionic** by [Pipetto-crypto](https://github.com/Pipetto-crypto/winlator)
  - **Winlator (coffincolors fork)** by [coffincolors](https://github.com/coffincolors/winlator)
  - Ubuntu RootFs (Bionic Beaver): [releases.ubuntu.com/bionic](https://www.google.com/search?q=https://releases.ubuntu.com/bionic)
  - Wine: [winehq.org](https://www.winehq.org/)
  - Box86/Box64 by [ptitseb](https://github.com/ptitSeb)
  - FEX-Emu by [FEX-Emu](https://github.com/FEX-Emu/FEX)
  - PRoot: [proot-me.github.io](https://proot-me.github.io)
  - Mesa (Turnip/Zink/VirGL): [mesa3d.org](https://www.mesa3d.org)
  - DXVK: [github.com/doitsujin/dxvk](https://github.com/doitsujin/dxvk)
  - VKD3D: [gitlab.winehq.org/wine/vkd3d](https://gitlab.winehq.org/wine/vkd3d)
  - D8VK: [github.com/AlpyneDreams/d8vk](https://github.com/AlpyneDreams/d8vk)
  - CNC DDraw: [github.com/FunkyFr3sh/cnc-ddraw](https://github.com/FunkyFr3sh/cnc-ddraw)
  - [ptitseb](https://github.com/ptitSeb) (Box86/Box64), [Danylo](https://blogs.igalia.com/dpiliaiev/tags/mesa/) (Turnip), [alexvorxx](https://github.com/alexvorxx) (Mods/Tips) and others.
  - Frame Generation (LSFG): adapted from [Eden’s LSFG implementation](https://git.eden-emu.dev/eden-emu/eden/src/branch/master/src/video_core/frame_gen).
  - **WinNative**: credit for half of the Steam integration, from [WinNative](https://github.com/WinNative-Emu/WinNative).
  - **KGSL GPU load monitoring**: adapted from [Bannerlator](https://github.com/The412Banner/Bannerlator), commit [`0ab0473`](https://github.com/The412Banner/Bannerlator/commit/0ab047311ccc55b2911d984727d2d57ac6c0ebf7), originally ported from [DroidDeck](https://github.com/Droid-Deck/DroidDeck) PRs [#1969](https://github.com/Droid-Deck/DroidDeck/pull/1969) and [#1981](https://github.com/Droid-Deck/DroidDeck/pull/1981). Ludashi uses the read-only GPU load fallback, without the GPU clock reader.
  - **BLDP incremental APK updates**: original implementation by [The412Banner](https://github.com/The412Banner) in Bannerlator, commits [`89960a5`](https://github.com/The412Banner/Bannerlator/commit/89960a5c65343e8b75c00e9755a7b8a3b6abc91f) and [`82399dc`](https://github.com/The412Banner/Bannerlator/commit/82399dc898f089dc9a0d85db32bf960980fd4fa7). Ludashi retains BLDP compatibility alongside its new LDU1 format.
  - **itch.io integration**: credits to [DroidDeck](https://github.com/Droid-Deck/DroidDeck) for API and implementation references: store, library and installation in PR [#1064](https://github.com/Droid-Deck/DroidDeck/pull/1064), commit [`7370145`](https://github.com/Droid-Deck/DroidDeck/commit/7370145f89d77b03badefb6f59c0e74710bf8d10); store browsing in PR [#1473](https://github.com/Droid-Deck/DroidDeck/pull/1473); and version selection and free-game installation in PR [#1503](https://github.com/Droid-Deck/DroidDeck/pull/1503).

## License

Like Winlator Ludashi, this project is licensed under the [GNU General Public License v3.0](LICENSE). Third-party licenses and the original Winlator MIT notice are preserved in [THIRD_PARTY_NOTICES.txt](THIRD_PARTY_NOTICES.txt).
