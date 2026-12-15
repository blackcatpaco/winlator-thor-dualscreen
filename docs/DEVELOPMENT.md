# Development notes

How the VotV Dual Screen app is put together. For players, see the [README](../README.md).

A Voices of the Void launcher for the AYN Thor. [Winlator Ludashi](https://github.com/StevenMXZ/winlator-ludashi)
does the work under the hood (Wine, Box64/FEX, DXVK, Turnip), but none of its menus are shown. The app opens
straight to its own launcher (`thor/VotvLauncherActivity.java`):

1. **Game files**: asks for file access, then finds or lets you pick the folder with your own copy of the game
   (`VotV/Binaries/Win64/VotV-Win64-Shipping.exe` + `VotV-WindowsNoEditor.pak`). GET THE GAME opens the creator's page.
2. **Prepare**: installs the Windows layer and creates one hidden container for the game (`thor/VotvGame.java`),
   then reads the panel art from your pak.
3. **Home**: PLAY, SETTINGS (resolution, frame cap, DX11/DX12/Vulkan, CPU translation speed, GPU driver incl.
   importing a Turnip .zip, async shaders, performance overlay, bottom panel on/off), CHANGE GAME FILES.

In game, back asks to quit, and the bottom panel's GAME tab has QUIT GAME (tap twice). The four-finger Winlator
menu is disabled.

## Install with Obtainium
Every push to `main` builds an APK and publishes it under Releases (`thor-v5.0.N`).
In Obtainium, add this repository's URL.

The APK is signed with its own key and uses Ludashi's package name, so uninstall the regular Ludashi first
(back up your containers).

## Voices of the Void panel
Pages: DOWNLOAD (frequency/polarity knobs: hold E + mouse wheel), COORDS, MAP (dish sites, CALIBRATE types
`sd.cal <dish>`), BASE (console macros, daily jobs, notepad), KIT (hotbar, actions, trackpad, keyboard, ATV mode), GAME (credits, quit).

**No game files are included in this repository or the APK.** The launcher links to the creator's
page, [mrdrnose.itch.io/votv](https://mrdrnose.itch.io/votv), and asks for your own copy of the game. It then reads
a few textures and fonts from your local `VotV-WindowsNoEditor.pak` into the app's private storage
(`thor/VotvPak.java`, `VotvTexture.java`, `VotvRestyle.java`). Without it the panel uses a plain look with
bundled open fonts (VT323, Nixie One; SIL OFL, licences in `app/src/main/assets/thor`).

Settings (shared preferences): `thor_bottom_panel_enabled` (default true), `thor_bottom_panel_layout`
(`votv` or `trackpad`), `thor_bottom_panel_keys` for the trackpad layout's hotkeys.

## Code
`app/src/main/java/com/winlator/cmod/thor/`: `BottomScreenController` shows a `BottomPanel` on the secondary
display through an Android `Presentation`; `InputBridge` injects mouse and keys into Winlator's X server.
