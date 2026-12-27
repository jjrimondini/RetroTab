# RetroTab

A personal GBA / GB / GBC / N64 / DS / 3DS / PSP emulator for Android tablets. It needs Android 10 or later and an arm64 device, and it is designed for Android 16.

> The app follows the tablet's language: it is available in English and Italian.

## Compatibility
| | Requirement |
|---|---|
| Android | 10 (API 29) or later; built for Android 16 (API 36) |
| Processor | 64-bit ARM (`arm64-v8a`). 32-bit ARM and x86 devices are not supported |
| Graphics | OpenGL ES 3.0 or later |
| Screen | Landscape. The interface is designed for tablets |
| Controls | Touch screen, or a Bluetooth/USB gamepad |
| Free space | About 80 MB for the APK, plus the installed app and your games, which are copied into it. PSP games can exceed 1 GB each |

GBA, GB and GBC games are light to run. N64, DS and especially 3DS and PSP depend on how powerful the tablet is: 3DS and PSP support is experimental, and some games may run slowly or not start. PS Vita is not supported.

See [Supported consoles](#supported-consoles) for the file formats, and [Moving a game from another emulator](#moving-a-game-from-another-emulator) for the compatible saves.

## Installation
1. **Download the APK:** open the [latest release](../../releases/latest) on your tablet and download `RetroTab-x.y.apk` from the *Assets* section.
2. **Install it:** open the downloaded file. The first time, Android asks you to allow installs from that app (browser, Files, …): tap **Settings → Allow from this source**, then go back and tap **Install**.
3. **Add your games:**
   - open RetroTab and tap **Add ROMs**, then pick one or more files, `.zip` archives included;
   - or tap **From folder** to import every ROM in a folder.
   - Each game is sorted into its console's tab by file extension.
4. **Play:** tap a game to start it. The **≡** button in the bottom-left corner, or the Back gesture, opens the pause menu, where you can save and load states.

**Updating:** download the APK of the new release and install it over the existing app. Your games and saves are kept, because every release is signed with the same key. As a precaution, you can export a backup first: ⋮ menu → **Export saves (.zip)**.

**With Termux,** after `pkg install gh`, `gh auth login` and `termux-setup-storage`:
```bash
gh release download --repo jjrimondini/retrotab --pattern '*.apk' -D ~/storage/downloads --clobber
termux-open ~/storage/downloads/RetroTab-*.apk
```

**Via USB from a PC:** enable Developer options → USB debugging on the tablet, then run `adb install -r RetroTab-x.y.apk`.

## Supported consoles
RetroTab is a frontend built on [LibretroDroid](https://github.com/Swordfish90/LibretroDroid), compiled from source in `third_party/libretrodroid`, and on these libretro cores:

| Console | Core | Extensions |
|---|---|---|
| GBA | mGBA | `.gba` |
| GB / GBC | Gambatte | `.gb` `.gbc` `.sgb` |
| N64 | Mupen64Plus-Next (GLES3) | `.z64` `.n64` `.v64` |
| DS | DeSmuME (no BIOS needed) | `.nds` |
| 3DS (experimental) | Citra | `.3ds` `.cci` `.cxi` `.3dsx` (decrypted ROMs only; `.cia` files are not supported) |
| PSP (experimental) | PPSSPP (no BIOS needed) | `.iso` `.cso` `.chd` `.pbp` |

On DS and 3DS the two screens are stacked vertically, and you use the bottom screen with your finger.

ROMs can also be imported inside `.zip` files. The app includes no ROMs or BIOS files: use dumps of games you own.

## Saves
- **In-game saves (SRAM/EEPROM/Flash):** stored in `saves/`. They are loaded when a game starts and saved automatically every 30 s, when the app goes to the background, and on exit. Writes are atomic.
- **Save states:** there are 4 manual slots (≡ menu → **Save state** / **Load state**). There is also an automatic state, written when you exit or the app goes to the background. When you reopen a game you can choose **Resume**.
- **Backup:** ⋮ menu → **Export saves (.zip)** / **Import backup or saves (.zip, .sav)**. The backup also includes `core-saves/` and `system/`, where Citra (3DS) and PPSSPP (PSP, in `core-saves/PSP/SAVEDATA`) write their own saves, and your control configurations. Android Auto Backup copies `saves/`, `core-saves/` and `controls/`.

## Moving a game from another emulator
You can move the in-game save, which is a `.sav`, `.srm` or `.sa1` file, also inside a `.zip`. Save states from other emulators (for example John GBA's `.st0` files) are not compatible.
1. In the other emulator, save inside the game, for example Menu → Save in Pokémon. A save state is not enough: if you never saved inside the game, the `.sav` file is blank and RetroTab rejects it.
2. Copy the `.sav` file to the tablet.
3. In RetroTab, do one of these:
   - long-press the game → **Import save (.sav or .zip) from another emulator**;
   - ⋮ menu → **Import backup or saves (.zip, .sav)**, if the save has the same name as the ROM;
   - in **Add ROMs**, select the ROM and the `.sav` file together. They must have the same name.
4. Start the game and choose "Continue" in the game's own menu.

The previous save is kept as a backup copy in `saves/<CONSOLE>/<game>.srm.bak`. To take your progress back to the other emulator, use **Export save (.sav)**. If the core rejects the file, the app warns you and does not overwrite it.

## Controls
You can move and resize every control: ≡ menu → **Controls**. Each console has the default layout plus 4 configurations of your own, which you can rename.
- Tap **Edit**, drag a control to move it, and use the slider to resize it (50–200%).
- Matching controls on the two sides, such as L and R, move and resize together.
- Each console remembers the last configuration used, for all its games.

The touch controls change depending on the console. The **≡** button in the bottom-left corner, or the Back gesture, opens the pause menu. If you connect a Bluetooth or USB gamepad, the touch controls hide automatically, and the gamepad's Home/Mode button opens the menu.

## Building
You need JDK 17 and the Android SDK, with these components:
- platform 36;
- NDK 28.2.13676358;
- CMake 3.22.1.

Put the SDK path in `local.properties`.

```powershell
.\scripts\fetch-cores.ps1          # downloads the cores into app/src/main/jniLibs
$env:JAVA_HOME = "<path to JDK 17>"
.\gradlew.bat assembleRelease      # APK: app\build\outputs\apk\release\app-release.apk
```

The release build is signed with the key named in `keystore.properties`, which is excluded from git; the build stops if it is missing. To build your own copy, create a keystore with `keytool` and a `keystore.properties` file with the `storeFile`, `storePassword`, `keyAlias` and `keyPassword` entries.

## Licenses and source code
RetroTab is distributed under the **GNU GPL version 3** (see [LICENSE](LICENSE)), because it includes LibretroDroid, which is GPLv3. RetroTab's source code is in this repository.

The APK also contains components from other open source projects. They are used unmodified unless stated otherwise, and their source code is available at the links below.

| Component | Role in RetroTab | License | Source code |
|---|---|---|---|
| LibretroDroid | engine that runs the cores | GPLv3 | [Swordfish90/LibretroDroid](https://github.com/Swordfish90/LibretroDroid) |
| RadialGamePad | touch controls | GPLv3 | [Swordfish90/RadialGamePad](https://github.com/Swordfish90/RadialGamePad) |
| mGBA | GBA core | MPL 2.0 | [libretro/mgba](https://github.com/libretro/mgba) |
| Gambatte | GB / GBC core | GPLv2 | [libretro/gambatte-libretro](https://github.com/libretro/gambatte-libretro) |
| Mupen64Plus-Next | N64 core | GPLv2 | [libretro/mupen64plus-libretro-nx](https://github.com/libretro/mupen64plus-libretro-nx) |
| DeSmuME | DS core | GPLv2 | [libretro/desmume](https://github.com/libretro/desmume) |
| Citra | 3DS core | GPLv2 or later | [libretro/citra](https://github.com/libretro/citra) |
| PPSSPP | PSP core and its support files | GPLv2 or later | [hrydgard/ppsspp](https://github.com/hrydgard/ppsspp) |
| AndroidX, Jetpack Compose, Kotlin | UI and base libraries | Apache 2.0 | [android.googlesource.com](https://android.googlesource.com/platform/frameworks/support/), [JetBrains/kotlin](https://github.com/JetBrains/kotlin) |

**Notes on components:**
- **LibretroDroid** is included as source code in `third_party/libretrodroid`, based on the commit recorded in `third_party/libretrodroid/UPSTREAM_COMMIT`. The only changes are small fixes so that it builds with the current NDK: missing includes, the manifest and the build script.
- **The cores** are the Android arm64 *nightly* builds from the [libretro buildbot](https://buildbot.libretro.com/nightly/android/latest/arm64-v8a/). Each RetroTab release uses the cores downloaded with `scripts/fetch-cores.ps1` on the day it was built. The matching source code is in the repositories listed above.

RetroTab is not affiliated with Nintendo and contains no ROMs, BIOS files or other copyrighted material. Use copies of games you own.
