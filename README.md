# Poké3DS — Android Nintendo 3DS Emulator for Pokémon

**Poké3DS** is an Android Nintendo 3DS emulator built on [Azahar](https://github.com/azahar-emu/azahar) (`2125.1.3`) with three Pokémon-focused features built directly into the emulator:

1. **Built-in universal Pokémon save file editor** for every Pokémon game playable on 3DS (Gen 6, Gen 7, Virtual Console Gen 1 & 2, and spinoffs/utilities).
2. **Live in-game trade evolution (`⇄ Evolve`)** — evolve trade-evolution Pokémon in memory while playing with no trading required.
3. **On-screen Fast-Forward (`▶▶`)** and mobile Vulkan performance tuning defaults.

> [!IMPORTANT]
> **No copyrighted ROMs, BIOS files, encryption keys, or game saves are included.** You must supply your own legally dumped Nintendo 3DS games.

---

## Download (Android ARM64)
Grab the latest APK from **[GitHub Releases](https://github.com/scariathomas/poke3ds/releases/latest)**:
- **File:** `Poke3DS-v1.0.0-arm64-v8a.apk`
- **Target:** Android 10+ (`minSdk 29`), `arm64-v8a`
- **Package ID:** `com.poke3ds.emulator.debug` (debug-signed `vanillaRelWithDebInfoLite` build: `-O3` Release + thinLTO native core, `isDebuggable = false`)

---

## Key Features

### 1. Live In-Game Trade Evolution (`⇄ Evolve`)
- Tap the emerald **`⇄ Evolve`** pill on screen (or open **Drawer → Trade Evolve (No Trade)**) while your save is loaded in-game.
- Scans live FCRAM for **Gen 6/7 encrypted `6×260` PK6/PK7 party arrays** (including duplicate encrypted mirrors) as well as **Virtual Console Gen 1 (`44`-byte)** and **Gen 2 (`48`-byte)** party WRAM blocks.
- Supports **Evolve** (consumes required held item), **Force** (bypass a missing held item), and **Evolve All** (when 2+ distinct slots are ready) using PKHeX-derived rules in `trade_evos.json`.
- Open your Party/Summary screen to confirm the evolution, then save normally in-game to keep it.
- **Hide / Unhide:** Long-press the pill or tap **Hide Button** to hide it. Restore it anytime from **Drawer → Overlay Options → Show Trade Evolve Button** or **Drawer → Trade Evolve (No Trade) → Show Button**.
- An offline **`⇄ Trade Evolve`** button is also available inside the Save Editor's Pokémon detail dialog.

### 2. Built-In Universal Save File Editor
- **Gen 6 Mainline (`main`, 415 KB / 483 KB)** — *Pokémon X, Y, Omega Ruby, Alpha Sapphire* (plus ROM hacks sharing XY/ORAS layouts):
  - Party (6) & PC Boxes (31 × 30 = 930) with bundled `pokesprite` regular & shiny icons.
  - Full editing: Species, Form, Nickname, Level/EXP, Nature, Ability (including unrestricted custom Ability IDs), Held Item, Poké Ball, Gender, Shiny toggle, Friendship, Egg flag, OT/TID/SID, Moves 1–4 + PP + PP Ups.
  - **Unrestricted** IVs (0–31), **EVs (0–255 per stat, no 510 total cap)**, and **direct live party stats up to 65535**.
  - Trainer Info (Name, TID/SID, Money, BP, Playtime, Gym Badges, Unlock All Pokédex), Bag Editor, `.pk6` export, retail encrypted empty-slot sanitization, and CRC-16/CCITT-FALSE block checksums across all 55/58 blocks.
- **Gen 7 Mainline (`main`, 441 KB / 445 KB)** — *Pokémon Sun, Moon, Ultra Sun, Ultra Moon* (plus ROM hacks sharing SM/USUM layouts):
  - Party (6) & PC Boxes (32 × 30 = 960), Trainer (Display ID & Island Stamps), Bag (incl. Z-Crystals & USUM Rotom Powers), Hyper Training flags, Pokédex unlock, unrestricted EVs/Stats/Abilities, `.pk7` export.
  - `CRC16Invert` block checksums across all 37/39 blocks **plus full `MemeCrypto` save signing** (SHA-256 → SHA-1 → AES-ECB → RSA-768).
- **Virtual Console Gen 1 (`sav.dat`, 32 KB)** — *Pokémon Red, Blue, Yellow, Green*:
  - Party (6), PC Boxes (12 × 20), Trainer, BCD Money, Badges, Playtime, Bag & PC Items, Pokédex, DVs (0–15 + Shiny preset), Stat Exp (0–65535), direct Stats override, 8-bit complement checksum.
- **Virtual Console Gen 2 (`sav.dat`, 32 KB / 64 KB)** — *Pokémon Gold, Silver, Crystal*:
  - Party (6), PC Boxes (14 × 20), Trainer, Money, 16 Johto/Kanto Badges, Playtime, Bag pockets, Pokédex, Held Items, Friendship, DVs/Shiny preset, Stat Exp, direct Stats override, GS 5-slice / Crystal backup mirroring & dual 16-bit checksums.
- **3DS Pokémon Spinoffs & Utility Apps** — *Super Mystery Dungeon, Gates to Infinity, Rumble Blast, Rumble World, Shuffle, Picross, Battle Trozei, Detective Pikachu, Dream Radar, Pokémon Bank, Poké Transporter, Art Academy, Pokédex 3D*:
  - Built-in **Universal Value Scanner** (`u32 LE`, `u16 LE`, `ASCII`, `UTF-16LE`), **Two-Save Diff Finder**, **Raw Hex Inspector & Offset Patcher**, and timestamped **Backup / Restore / Export**.
- **Automatic Backups & Save → Restart:** Every save write stores a timestamped `.bak` under `poke3ds_backups/<TitleID>/`. From in-game **Drawer → Pokémon Save Editor**, tapping **SAVE → Restart Game** automatically relaunches the emulator straight into your edited save.

### 3. Fast-Forward (`▶▶`) & Mobile Performance Defaults
- Tap the **`▶▶ 1x`** pill (or **Drawer → Fast Forward**) to toggle turbo speed (`3x` default); long-press to pick **`1.5x / 2x / 3x / 4x / MAX`**.
- Defaults tuned for mid-range mobile GPUs (e.g., Mali-G57): `async_shader_compilation=true`, `disable_right_eye_render=true`, `shaders_accurate_mul=false`, `turbo_limit=300`, plus Vulkan surface lifecycle guards.

---

## Building from Source (Android ARM64)
Requirements: JDK 17, Android SDK API 35, Build-Tools 35.0.0, NDK `27.2.12479018`, CMake `3.31.6`.

```bash
git clone --recursive https://github.com/scariathomas/poke3ds.git
cd poke3ds/src/android

# Run unit tests (optional PKHeX cross-check fixtures skipped if not supplied)
./gradlew :app:testVanillaDebugUnitTest

# Build optimized Release-native ARM64 APK (debug-signed, no R8 strip)
./gradlew :app:assembleVanillaRelWithDebInfoLite
```

Output APK:
`src/android/app/build/outputs/apk/vanilla/relWithDebInfoLite/app-vanilla-relWithDebInfoLite.apk`

---

## License & Attribution
- Emulator core based on **[Azahar](https://github.com/azahar-emu/azahar)** (`2125.1.3`) / **Citra Emulator Project** (GPLv2 or any later version — see [license.txt](license.txt) and the original upstream README in [README_AZAHAR.md](README_AZAHAR.md)).
- Gen 6/7/1/2 save structure references, trade-evolution rules, and `MemeCrypto` signing specification derived from **PKHeX.Core** (GPLv3). Combining GPLv2+ with GPLv3 makes the combined work licensed under **GPLv3**.
- Bundled Pokémon & Poké Ball icons: **pokesprite** (MIT License — see [POKESPRITE_LICENSE.md](src/android/app/src/main/assets/sprites/POKESPRITE_LICENSE.md)).
- Pokémon is a trademark of Nintendo / Creatures Inc. / GAME FREAK inc. Poké3DS is an independent, non-commercial open-source project.
