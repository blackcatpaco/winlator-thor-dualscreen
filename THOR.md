# AYN Thor dual-screen edition

This fork of [Winlator Ludashi](https://github.com/StevenMXZ/winlator-ludashi) puts a touch control panel on the
AYN Thor's bottom screen while a game runs on the top screen.

## Install with Obtainium
Every push to `main` builds an APK and publishes it under Releases (`thor-v5.0.N`).
In Obtainium, add this repository's URL. Because the repository is private, Obtainium needs a GitHub
personal access token (Settings > GitHub > Personal access token, read-only "Contents" access to this repo).

The APK is signed with its own key and uses Ludashi's package name, so uninstall the regular Ludashi first
(back up your containers).

## Voices of the Void panel
Pages: DOWNLOAD (frequency/polarity knobs: hold E + mouse wheel), COORDS, MAP (dish sites, CALIBRATE types
`sd.cal <dish>`), BASE (console macros, daily jobs, notepad), KIT (hotbar, actions, trackpad, keyboard, ATV mode), SETUP.

**No game files are included in this repository or the APK.** On first run the SETUP page links to the creator's
page, [mrdrnose.itch.io/votv](https://mrdrnose.itch.io/votv), and asks for your own copy of the game. It then reads
a few textures and fonts from your local `VotV-WindowsNoEditor.pak` into the app's private storage
(`thor/VotvPak.java`, `VotvTexture.java`, `VotvRestyle.java`). Without it the panel uses a plain look with
bundled open fonts (VT323, Nixie One; SIL OFL, licences in `app/src/main/assets/thor`).

Settings (shared preferences): `thor_bottom_panel_enabled` (default true), `thor_bottom_panel_layout`
(`votv` or `trackpad`), `thor_bottom_panel_keys` for the trackpad layout's hotkeys.

## Code
`app/src/main/java/com/winlator/cmod/thor/`: `BottomScreenController` shows a `BottomPanel` on the secondary
display through an Android `Presentation`; `InputBridge` injects mouse and keys into Winlator's X server.
