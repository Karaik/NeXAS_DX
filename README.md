<p align="center">
  <a href="docimages/readme/amber-visor.svg"><img src="docimages/readme/dive-x.webp" width="100%" alt="NeXAS_DX — amber visor between Schwertiger and Moribito II"></a>
</p>

<p align="center"><strong>English</strong> &nbsp;·&nbsp; <a href="README_zh.md">简体中文</a> &nbsp;·&nbsp; <a href="README_ja.md">日本語</a></p>

<p align="center">
  <strong>Convert NeXAS game data, edit BSDX stages and bring new machines into DiveX.</strong>
</p>

<p align="center">
  <a href="https://github.com/Karaik/NeXAS_DX/releases"><img alt="Windows releases" src="https://img.shields.io/badge/Windows-Download-e86422?style=flat-square"></a>
  <a href="pom.xml"><img alt="JDK 17" src="https://img.shields.io/badge/JDK-17-294461?style=flat-square"></a>
  <a href="pom.xml"><img alt="JavaFX 21" src="https://img.shields.io/badge/JavaFX-21-187ea7?style=flat-square"></a>
  <a href="LICENSE"><img alt="MIT License" src="https://img.shields.io/badge/License-MIT-33435b?style=flat-square"></a>
</p>

<p align="center">
  <a href="docs/stage-studio.md">Stage Studio</a> &nbsp;·&nbsp;
  <a href="docs/workspace.md">Desktop guide</a> &nbsp;·&nbsp;
  <a href="docs/project-deep-dive/bhe-playable-rework/玩家指南.md">Player guide</a> &nbsp;·&nbsp;
  <a href="tools/bfe_delivery/README.md">Build a MOD</a> &nbsp;·&nbsp;
  <a href="docs/README.md">Documentation</a>
</p>

For a **text-only workspace**, launch `NeXASStageStudio-SFW.exe` or `NeXASConverter-SFW.exe`. Press **F8** to switch in linked windows. Edit the script, inspect coordinates and search maps without displaying artwork. **F5** checks the draft and **Ctrl+Enter** applies it. [SFW guide · 40–49](docs/sfw.md)

## Build a Hell campaign in Stage Studio

Open **NeXASStageStudio.exe** to drag units onto a map or edit the same stage in high-level pseudocode and low-level native calls. **Names** switches labels between English and Japanese. The included **OVERDRIVE** project adds stages 101–120 on 20 different BALDR HEART EXE maps. Each stage opens with four distinct enemies in a mirrored formation at Hell level 101.

<p align="center">
  <a href="docimages/readme/stage-studio.webp"><img src="docimages/readme/stage-studio.webp" alt="Stage Studio with four different enemies in the original DX 72 formation on an offshore BHE map" width="100%"></a>
</p>

[Numbered walkthrough](docs/stage-studio.md#主界面) · **01** Project and save · **02** EN / JP names · **03** Game folder · **04** Stage list · **05** Difficulty and map · **06** Enemies · **07** Player spawn · **08** Waves · **09** Script · **10** Export Pack

Stage Studio ships with v1.4.0. Map artwork and game data come from your local DiveX installation with the character MOD. [Editor guide and stage list](docs/stage-studio.md) · [Editable project](src/main/resources/stage/overdrive.json)

## Inside the Hell Script editor

Open an extracted **BALDR SKY DiveX** resource folder in NeXAS_DX. Pick a stage on the left to inspect its map, enemy slots and BIN script together. Stage 071 below loads four variants of Kagerou.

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

Use **ASM** for instruction-level edits and **Pseudo** to follow the calls. Preserve the metadata used to reconstruct unchanged lines. [BIN editor reference](docs/bin-pseudo-editor.md)

</details>

## 20 machines in one DiveX roster

The porting pipeline combines **1 JINKI**, **10 BALDR HEART EXE** and **9 BALDR FORCE EXE** machines. Nine BHE pilots have six additional moves each. Tooru uses the expressive PS2 recordings for both character selection and combat.

<p align="center">
  <a href="docimages/readme/roster.webp"><img src="docimages/readme/roster.webp" alt="Twenty selection sprites from the installed MOD, in menu order from Akao through Ren" width="100%"></a>
</p>

These are the MOD’s selection sprites in menu order. [Find a pilot and try a combo](docs/project-deep-dive/bhe-playable-rework/玩家指南.md) · [Browse test records](docs/project-deep-dive/bhe-playable-rework/README.md)

## Your first conversion

1. Open a [Windows release](https://github.com/Karaik/NeXAS_DX/releases) or run the desktop app from source.
2. In **Workspace**, choose **BALDR SKY DIVEX**. Set **Input** to the folder containing your files, for example [the BSDX WAZ samples](src/main/resources/game/bsdx/waz). Scanning covers one directory level.
3. Clear **Lock output path** and choose a separate **Output** directory. Select `Kou.waz` and click **Parse selected**.
4. To rebuild, point **Input** at the exported JSON folder, choose a fresh output directory and use **Generate selected**. Keep the name `Kou.waz.json` and the `extensionName` field.

<p align="center">
  <a href="docimages/readme/workspace.png"><img src="docimages/readme/workspace.png" alt="Workspace with binary and JSON files for MEK, SPM and WAZ and the Kou files selected" width="100%"></a>
</p>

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
