<p align="center">
  <a href="docimages/readme/amber-visor.svg"><img src="docimages/readme/dive-x.webp" width="100%" alt="NeXAS_DX — amber visor between Schwertiger and Moribito II"></a>
</p>

<p align="center"><strong>English</strong> &nbsp;·&nbsp; <a href="README_zh.md">简体中文</a> &nbsp;·&nbsp; <a href="README_ja.md">日本語</a></p>

<p align="center">
  <strong>Convert NeXAS game data, edit BSDX stages and bring new machines into DiveX.</strong>
</p>

<p align="center">
  <a href="https://github.com/Karaik/NeXAS_DX/releases/latest"><img alt="Windows x64 v1.4.0" src="https://img.shields.io/badge/Windows_x64-v1.4.0-e86422?style=flat-square"></a>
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

## Windows x64 · v1.4.0

**[Download ZIP · 72.3 MiB](https://github.com/Karaik/NeXAS_DX/releases/download/v1.4.0/NeXASConverter-1.4.0-win-x64.zip)** · [Release notes](https://github.com/Karaik/NeXAS_DX/releases/tag/v1.4.0) · [SFW guide](docs/sfw.md)

Extract the entire ZIP and open one of the four launchers. Java is included. Keep `app` and `runtime` beside the executables. Game data and character MODs are separate.

| Choose a tool | Visual startup | Text-only startup |
| --- | --- | --- |
| Build a campaign in Stage Studio | `NeXASStageStudio.exe` | `NeXASStageStudio-SFW.exe` |
| Convert files or edit BIN scripts | `NeXASConverter.exe` | `NeXASConverter-SFW.exe` |

## One stage, two views

Press **F8** in Stage Studio to switch between the map and editable code. Both views below show **110 · Knuckle Carnival**. The four starting enemies, their coordinates and your project history stay in sync.

<p align="center">
  <a href="docimages/readme/stage-views.webp"><img src="docimages/readme/stage-views.webp" alt="Stage 110 in v1.4.0 with the visual deployment on the left and SFW code and coordinates on the right" width="100%"></a>
</p>

**On the map** · Drag a unit, choose a formation or add a wave. Open **Script** with Ctrl+E to edit formations in **High-level** or native calls in **Low-level**.

**In SFW** · Edit the script directly. **F5** checks the draft and **Ctrl+Enter** applies it. Use **Source → Save Source** to keep comments. **Names** switches labels between EN and JP in either view.

**OVERDRIVE** adds stages 101–120 to the original 100 stages. Each uses a different BHE map and starts with four distinct enemies at Hell level 101. Connect a compatible modded DiveX folder for map artwork and `05ModBfe.pac` export.

[Visual guide · 01–39](docs/stage-studio.md#主界面) · [SFW guide · 40–49](docs/sfw.md) · [Editable project](src/main/resources/stage/overdrive.json)

## Inside the Hell Script editor

Open an extracted **BALDR SKY DiveX** resource folder in NeXAS_DX. Pick a stage on the left to inspect its map, enemy slots and BIN script together. Stage 071 below loads four variants of Kagerou.

For the original **BIN Pseudo / ASM** editor, open **Hell Script** or right-click a BSDX `.bin` in **Workspace** and choose **Open as pseudo code**. The standalone editor writes to the selected file. Work on a copy.

<p align="center">
  <a href="docimages/readme/hell-script.png"><img src="docimages/readme/hell-script.png" alt="Hell Script editor showing stage 071, the arena preview, four enemy assignments and the embedded script" width="100%"></a>
</p>

**Save Metadata** writes stage settings to `mod/HellConfig.dat`. **Compile Back** writes the selected script to the `mod/` overlay. Package the changes with **Package Update4.pac**. [Open a stage →](docs/workspace.md#hell-script)

<details>
<summary><strong>Compare ASM and Pseudo for the same script</strong></summary>

In `Hell359：カゲロウ.bin`, the call at instruction `0015` in ASM appears as `LoadMek` in Pseudo. Select either image to read it at full resolution.

<p align="center">
  <a href="docimages/readme/script-asm.png"><img src="docimages/readme/script-asm.png" alt="ASM view with the LoadMek call at instruction 0015" width="49%"></a>
  <a href="docimages/readme/script-pseudo.png"><img src="docimages/readme/script-pseudo.png" alt="Pseudo view of the same four LoadMek calls" width="49%"></a>
</p>

**v1.4.0** · Use **Compile Back** before switching from **Pseudo** to **ASM** or reloading a BIN. Either action can discard uncompiled text. [BIN editor reference](docs/bin-pseudo-editor.md)

</details>

## 20 machines in one DiveX roster

The current MOD keeps the original 70 choices and adds the 20 machines in rows 8 and 9. Use the matching EXE and all five PACs together. The 123-ID roster needs the updated Stage Studio from this checkout. The v1.4.0 release uses the older BFE IDs. [Upgrade notes and save migration](tools/bfe_delivery/README.md#旧配装迁移)

The porting pipeline combines **1 JINKI**, **10 BALDR HEART EXE** and **9 BALDR FORCE EXE** machines. Nine BHE pilots have six additional moves each. Tooru uses the expressive PS2 recordings for both character selection and combat.

<p align="center">
  <a href="docimages/readme/roster.webp"><img src="docimages/readme/roster.webp" alt="Twenty selection sprites from the installed MOD, in menu order from Akao through Ren" width="100%"></a>
</p>

These are the MOD’s selection sprites in menu order. [Find a pilot and try a combo](docs/project-deep-dive/bhe-playable-rework/玩家指南.md) · [Browse test records](docs/project-deep-dive/bhe-playable-rework/README.md)

## Your first conversion

<p align="center">
  <a href="docimages/readme/workspace.png"><img src="docimages/readme/workspace.png" alt="Workspace in v1.4.0 with the engine, folders, Kou.waz selection and successful export log marked 01–04" width="100%"></a>
</p>

**01** · Open **Workspace** in `NeXASConverter.exe` and select **BALDR SKY DIVEX**.

**02** · Set **Input** to the [WAZ sample folder](src/main/resources/game/bsdx/waz). Clear **Lock output path** and choose a separate **Output** folder.

**03** · Select `Kou.waz` in **Binary files** and click **Parse selected**.

**04** · Check the log for one successful export. Open the output folder to find `Kou.waz.json`.

To rebuild, set **Input** to the JSON folder and choose a fresh **Output** folder. Keep `Kou.waz.json` and `extensionName` intact, then click **Generate selected**.

<details>
<summary><strong>Workspace support and filename rules</strong></summary>

| Engine | Parse | Generate |
| --- | --- | --- |
| **BSDX** · BALDR SKY DiveX | `.waz` `.mek` `.spm` `.grp` `.bin` `.dat` | Same formats |
| **BHE** · BALDR HEART EXE | `.waz` `.mek` `.spm` `.grp` | `.spm` `.grp` |
| **BFE** · BALDR FORCE EXE | `.waz` `.cpu` `.grp` and named DAT, SPR and MZX files | Same formats |
| **CLARIAS** | `.dat` `.mek` `.grp` | Same formats |
| **KINGDOM** | `.tfn` parser with a directory-scanning limitation | Unavailable |

BFE matches `Tama.dat`, `EquipmentInfo.dat`, `Tooru.dat`, `Tooru2.dat`, `Tooru.spr` and `Tooru.mzx` by name. Some codecs, including BSDX and BHE maps, are only exposed through the service layer. **BSDX Resources** is a placeholder. [Format notes and character encodings](docs/workspace.md)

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
<summary><strong>Package the JAR and Windows distribution</strong></summary>

Set `JAVA_HOME` to a JDK containing the JavaFX modules required by JavaPackager.

```powershell
mvn "-Dmaven.repo.local=$PWD\.mvn\repository" "-Dmaven.test.skip=true" "-Dpackager.jdk=$env:JAVA_HOME" package
```

The shaded JAR is `target/NeXAS_DX-1.4.0-FULL.jar`. The Windows distribution uses the name `NeXASConverter`.

</details>

<details>
<summary><strong>Build or resume the character MOD</strong></summary>

Prepare the [local source data](tools/bfe_source/README.md) first. The PowerShell entry runs the JUnit pipeline from this checkout. The desktop JAR does not include that runner.

```powershell
./tools/Invoke-ModPipeline.ps1
```

Use `-From Sou` or `-From Eight` to resume. To edit an existing installation, export one actor with `-Actor Tsukuyomi`, then add `-PackEdited` after editing. [Build inputs, output paths and voice groups](tools/bfe_delivery/README.md)

Add `-VerifyInstalled` to compare a rebuild with an existing release. The command leaves the installed game untouched. [Performance and verification results](docs/project-deep-dive/bhe-playable-rework/pipeline-performance-20261215.md)

</details>

> **Keep your work.** `mvn clean` deletes `target/`, which may contain the playable build, local edits and the only copy of your MOD ZIP.

### Source map

| Area | Entry points |
| --- | --- |
| Desktop | [MainApplication](src/main/java/com/giga/nexas/MainApplication.java) · [MainView.fxml](src/main/resources/fxml/MainView.fxml) |
| Formats | [DTO](src/main/java/com/giga/nexas/dto/AGENT.md) · [BinService](src/main/java/com/giga/nexas/service) · [Index relationships](docs/protocol-notes/index.md) |
| Porting | [JINKI V2](src/main/java/com/giga/nexas/transfer/jinki2bsdx/v2/structure-overview.md) · [BHE](src/main/java/com/giga/nexas/transfer/bhe2bsdx/README.md) · [BFE](src/main/java/com/giga/nexas/transfer/bfe2bsdx) |
| Orchestration | [PowerShell](tools/Invoke-ModPipeline.ps1) · [TestModPipeline](src/test/java/com/giga/nexas/bhe2bsdx/byJinki/TestModPipeline.java) · [Delivery tools](tools/bfe_delivery) |

## Acknowledgements and license

Special thanks to [kdw-code](https://github.com/kdw-code) for introducing me to reverse engineering and for the work that made this project possible.

The code is available under the [MIT License](LICENSE). Game artwork, data and third-party material remain subject to their respective rights and licenses.
