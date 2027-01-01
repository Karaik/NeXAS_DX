<p align="center">
  <a href="docimages/readme/amber-visor.svg"><img src="docimages/readme/dive-x.webp" width="100%" alt="NeXAS_DX — amber visor between Schwertiger and Moribito II"></a>
</p>

<p align="center"><strong>English</strong> &nbsp;·&nbsp; <a href="README_zh.md">简体中文</a> &nbsp;·&nbsp; <a href="README_ja.md">日本語</a></p>

<p align="center">
  <strong>Convert NeXAS game data, edit BSDX stages and bring new machines into DiveX.</strong>
</p>

<p align="center">
  <a href="https://github.com/Karaik/NeXAS_DX/releases/latest"><img alt="Windows x64 v1.5.0" src="https://img.shields.io/badge/Windows_x64-v1.5.0-e86422?style=flat-square"></a>
  <a href="pom.xml"><img alt="JDK 17" src="https://img.shields.io/badge/JDK-17-294461?style=flat-square"></a>
  <a href="pom.xml"><img alt="JavaFX 21" src="https://img.shields.io/badge/JavaFX-21-187ea7?style=flat-square"></a>
  <a href="LICENSE"><img alt="MIT License" src="https://img.shields.io/badge/License-MIT-33435b?style=flat-square"></a>
</p>

<p align="center">
  <a href="docs/sfw.md">SFW</a> &nbsp;·&nbsp;
  <a href="docs/stage-studio.md">Stage Studio</a> &nbsp;·&nbsp;
  <a href="docs/workspace.md">Desktop guide</a> &nbsp;·&nbsp;
  <a href="docs/project-deep-dive/bhe-playable-rework/玩家指南.md">Player guide</a> &nbsp;·&nbsp;
  <a href="tools/bfe_delivery/README.md">Build a MOD</a> &nbsp;·&nbsp;
  <a href="docs/README.md">Documentation</a>
</p>

## Windows x64 · v1.5.0

**[Download ZIP · 52.7 MiB](https://github.com/Karaik/NeXAS_DX/releases/download/v1.5.0/NeXASConverter-1.5.0-win-x64.zip)** · [Release notes](https://github.com/Karaik/NeXAS_DX/releases/tag/v1.5.0) · [SFW guide](docs/sfw.md)

Extract the entire ZIP and open one of the four launchers. Java is included. Keep `app` and `runtime` beside the executables. Game data and character MODs are separate.

> **v1.5.0** opens in light mode, supports the 127-unit roster and includes the 50-stage OVERDRIVE project. Check your installation under **Project → Game Compatibility**. [Benchmarks and regression results](docs/desktop-performance.md) · [Recommended equipment](docs/stage-studio.md#推荐配装)

| Choose a tool | Visual startup | Text-only startup |
| --- | --- | --- |
| Build a campaign in Stage Studio | `NeXASStageStudio.exe` | `NeXASStageStudio-SFW.exe` |
| Convert files or edit BIN scripts | `NeXASConverter.exe` | `NeXASConverter-SFW.exe` |

## One stage, two views

Stage Studio opens in **light mode**. Click **Dark** or press **F7** to change the theme. Press **F8** to switch between the map and editable code. The two views of **110 · Knuckle Carnival** below share the same formation and undo history.

<p align="center">
  <a href="docimages/readme/stage-views.webp"><img src="docimages/readme/stage-views.webp" alt="Stage 110 in the current build with a light map view and a dark text-only script editor" width="100%"></a>
</p>

**On the map** · Drag a unit, choose a formation or add a wave. Open **Script** with Ctrl+E to edit formations in **High-level** or native calls in **Low-level**.

**In SFW** · Edit the script directly. **F5** checks the draft and **Ctrl+Enter** applies it. Use **Source → Save Source** to keep comments. **Names** switches labels between EN and JP in either view.

**NIGHTMARE · source build** keeps the original 100 Hell stages and adds 156. Open **Project → Load NIGHTMARE · 101–256** in the matching editor. Try BHE’s six-enemy formation at 168 or the DX Nightmare remixes at 180, 194 and 200. The opening camera frames the starting enemies, using several shots for widely spaced groups.

All 56 stages from 201 to 256 have the **∞** rating. In 51 of them four enemies start and four reserves join one by one. **213, 217, 229, 230 and 235** adapt PS2 Hell 13, 17, 29, 30 and 35 with their original maps and music. Stage 213 holds the fifth enemy in reserve.

**[BsdxMechMods v3](https://github.com/johalon/BsdxMechMods/releases/tag/v3.0.0)** brings new combat tuning to the existing Tooru, Genha and both Leviathans, with updated Moribito equipment. Stage 235 follows the formation and AI from v3 stage 111. Hiyori stands in for Yuki. The roster stays at 127 units and 94 selection slots. Use the six matching files from this project, without the external DLL. [Build notes](tools/bfe_source/README.md#bsdxmechmods-v3)

[NIGHTMARE project](src/main/resources/stage/nightmare.json) · [Stage list](docs/project-deep-dive/bhe-playable-rework/nightmare-stages.md) · [BFE maps and music](docs/project-deep-dive/bhe-playable-rework/nightmare-bfe-media.md) · [OVERDRIVE sample](src/main/resources/stage/overdrive.json)

[Visual guide · 01–39](docs/stage-studio.md#主界面) · [SFW guide · 40–49](docs/sfw.md)

## Inside the Hell Script editor

Choose **Hell Script** and open an unpacked BALDR SKY DiveX directory. In row **014**, **Stage** shows the map and title, **Enemies** lists the eight menu slots and the right pane edits `Hell100：ノイ.bin`.

For the original **BIN Pseudo / ASM** editor, open **Hell Script** or right-click a BSDX `.bin` in **Workspace** and choose **Open as pseudo code**. The standalone editor writes to the selected file. Work on a copy.

<p align="center">
  <a href="docimages/readme/hell-script.png"><img src="docimages/readme/hell-script.png" alt="Hell Script row 014 with map 45, stage fields and the embedded BIN editor" width="100%"></a>
</p>

**Save Metadata** writes stage settings to `mod/HellConfig.dat`. **Compile Back** writes the selected script to the `mod/` overlay. Package the changes with **Package Update4.pac**. [Open a stage →](docs/workspace.md#hell-script)

<details>
<summary><strong>Compare ASM and Pseudo for the same script</strong></summary>

The two views below show `Hell100：ノイ.bin`. Pseudo groups the operand instructions into a single `LoadMek` call. Click an image for a closer look.

<p align="center">
  <a href="docimages/readme/script-asm.png"><img src="docimages/readme/script-asm.png" alt="ASM instructions from Hell100" width="49%"></a>
  <a href="docimages/readme/script-pseudo.png"><img src="docimages/readme/script-pseudo.png" alt="Pseudo view of Hell100 with LoadMek selected" width="49%"></a>
</p>

Switching **Pseudo / ASM**, reloading or closing asks how to handle your edits. A failed compile keeps the draft open. [BIN editor controls and shortcuts](docs/bin-pseudo-editor.md)

</details>

## 24 new pilots across two selection pages

**01 DX** keeps all 70 original choices. **02 EXTRA** holds 24 additions. Move down from row seven, press Page Down, use the mouse wheel or click the page above the pilot name. Up and down wrap within the current column. The last row skips empty cells. [See both pages](docimages/readme/guide/pages.webp)

The 127-ID build keeps the 103 original units and adds **1 JINKI**, **10 BALDR HEART EXE** and **13 BALDR FORCE EXE** units, including Shindou, Kiyoka, Hiyorin and Fou from the PS2 bonus mode. Each added unit has its own default CPU. Use the matching executable with the amber visor icon and all five PACs. [Upgrade notes and save migration](tools/bfe_delivery/README.md#旧配装迁移)

**Quick exit** is on by default. In **機能拡張 → 戦闘関連**, select **自機の早期退場** just below **オーバーキラー**. Your unit can leave at zero HP without waiting for further hits. [See the switch](docimages/readme/guide/early-exit.webp) · [Weapon tests](docs/project-deep-dive/bhe-playable-rework/README.md#武装预览实测)

**Hell and Survival** offer four optional coin purchases. They raise the player's maximum from 2,000 HP and four boosters to 4,000 HP and six boosters. Normal Survival adds 24 opponents and 119 maps. ES stays unchanged. All 114 BHE maps have [combat radar](docimages/readme/guide/radar.webp). The five PS2 arenas use menu thumbnails only.

**Combat camera** · Under **機能拡張 → 戦闘関連**, turn on **戦闘カメラ距離** and choose **ワイド** or **超ワイド**. Use **空中の自機追従** independently to keep your unit in view during aerial combos. Turn both controls off to restore normal tracking. The four paid upgrades now appear under **耐久力ブロック** and **ブースター**. [Menu guide](docs/project-deep-dive/bhe-playable-rework/玩家指南.md#战斗镜头与空中追踪)

**Back up your Save folder before upgrading.** Map history now has 514 entries. Keep the six MOD files together. The new executable supports 256 weapon slots per pilot. Restore the matching save before reverting to an older version. [Sou's 213 weapons, including all 36 FEI actions](docs/project-deep-dive/bhe-playable-rework/玩家指南.md#瀧沢-蒼--シュベルティーガ)

<p align="center">
  <a href="docimages/readme/roster.webp"><img src="docimages/readme/roster.webp" alt="The 24 new units in selection order, from Akao through Fou, with their permanent IDs" width="100%"></a>
</p>

[Find each pilot and try a combo](docs/project-deep-dive/bhe-playable-rework/玩家指南.md) · [See the in-game page layout](docimages/readme/guide/roster.webp) · [Review the test records](docs/project-deep-dive/bhe-playable-rework/README.md)

## Your first conversion

<p align="center">
  <a href="docimages/readme/workspace.png"><img src="docimages/readme/workspace.png" alt="Workspace in v1.5.0 with the engine, folders, Kou.waz selection and successful export log marked 01–04" width="100%"></a>
</p>

**01** · Open **Workspace** in `NeXASConverter.exe` and select **BALDR SKY DIVEX**.

**02** · Set **Input** to the [WAZ sample folder](src/main/resources/game/bsdx/waz). Clear **Lock output path** and choose a separate **Output** folder.

**03** · Select `Kou.waz` in the WAZ card and click **Parse selected**.

**04** · Look for **1 converted** in Activity. The output folder now contains `Kou.waz.json`.

To rebuild, set **Input** to the JSON folder and choose a fresh **Output** folder. Keep `Kou.waz.json` and `extensionName` intact, then click **Generate selected**.

<details>
<summary><strong>Workspace support and filename rules</strong></summary>

| Engine | Parse | Generate |
| --- | --- | --- |
| **BSDX** · BALDR SKY DiveX | `.waz` `.mek` `.spm` `.grp` `.bin` `.dat` | Same formats except `__GLOBAL.bin` |
| **BHE** · BALDR HEART EXE | `.waz` `.mek` `.spm` `.grp` | `.spm` `.grp` |
| **BFE** · BALDR FORCE EXE | `.waz` `.cpu` `.grp` and named DAT, SPR and MZX files | Same formats |
| **CLARIAS** | `.dat` `.mek` `.grp` | Same formats |
| **KINGDOM** | `.tfn` | Read only |

BFE identifies `Tama.dat`, `EquipmentInfo.dat`, `Tooru.dat`, `Tooru2.dat`, `Tooru.spr` and `Tooru.mzx` by name. Use `windows-31j` for Japanese text or `GBK` for the tested Simplified Chinese files. Keep the same encoding when rebuilding. [Folder behavior, supported formats and limitations](docs/workspace.md)

</details>

## Build from source

The [Maven project](pom.xml) targets Windows with JDK 17, JavaFX 21 and Maven 3.9+. Run these commands in PowerShell.

```powershell
git clone --branch develop https://github.com/Karaik/NeXAS_DX.git
cd NeXAS_DX
mvn "-Dmaven.repo.local=$PWD\.mvn\repository" compile
```

Open the project in your IDE and run `com.giga.nexas.MainApplication` for the desktop tools.

<details>
<summary><strong>Build the four Windows launchers</strong></summary>

Point `JAVA_HOME` at a full JDK 17 with JavaFX. In PowerShell 7, use Python 3.11+ to package the committed source into a fresh output directory.

```powershell
python -B tools/desktop_checks/build_image.py --out target/desktop-release
```

The image is in `target/desktop-release/NeXASConverter`. Run the [packaging and test checks](tools/desktop_checks/README.md) before distribution.

</details>

<details>
<summary><strong>Build or resume the character MOD</strong></summary>

Prepare the [local source data](tools/bfe_source/README.md) first. PowerShell compiles the main Java sources and starts the MOD pipeline directly. The desktop app uses a separate entry point. Add `-Offline` to use an existing Maven cache.

```powershell
./tools/Invoke-ModPipeline.ps1
```

Use `-From Sou` or `-From Neko` to resume. To edit an existing installation, export one actor with `-Actor Tsukuyomi`, then add `-PackEdited` after editing. [Build inputs, output paths and voice groups](tools/bfe_delivery/README.md)

Add `-VerifyInstalled` to compare a rebuild with an existing release. The command leaves the installed game untouched. [Performance and verification results](docs/project-deep-dive/bhe-playable-rework/pipeline-performance-20261215.md)

</details>

> **Keep your work.** `mvn clean` deletes `target/`, which may contain the playable build, local edits and the only copy of your MOD ZIP.

### Source map

| Area | Entry points |
| --- | --- |
| Desktop | [MainApplication](src/main/java/com/giga/nexas/MainApplication.java) · [MainView.fxml](src/main/resources/fxml/MainView.fxml) |
| Formats | [DTO](src/main/java/com/giga/nexas/dto/AGENT.md) · [BinService](src/main/java/com/giga/nexas/service) · [Index relationships](docs/protocol-notes/index.md) |
| Porting | [JINKI V2](src/main/java/com/giga/nexas/transfer/jinki2bsdx/v2/structure-overview.md) · [BHE](src/main/java/com/giga/nexas/transfer/bhe2bsdx/README.md) · [BFE](src/main/java/com/giga/nexas/transfer/bfe2bsdx) |
| Orchestration | [PowerShell](tools/Invoke-ModPipeline.ps1) · [ModPipeline](src/main/java/com/giga/nexas/transfer/pipeline/ModPipeline.java) · [Architecture guide (Chinese)](docs/mod-architecture.md) · [Delivery tools](tools/bfe_delivery) |

## Acknowledgements and license

Special thanks to [kdw-code](https://github.com/kdw-code) for introducing me to reverse engineering and for the work that made this project possible.

The code is available under the [MIT License](LICENSE). Game artwork, data and third-party material remain subject to their respective rights and licenses.
