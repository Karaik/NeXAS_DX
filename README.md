<div align="center">
  <img src="src/main/resources/images/head.png" width="152" alt="NeXAS_DX">
  <h1>NeXAS_DX</h1>
  <p>
    <strong>NeXAS resource conversion, BSDX stage editing and character porting</strong>
  </p>

  <p>
    <img src="https://img.shields.io/badge/Language-Java_17-ed8b00?style=flat-square&logo=openjdk" alt="Java">
    <img src="https://img.shields.io/badge/GUI-JavaFX_21-blue?style=flat-square" alt="JavaFX">
    <img src="https://img.shields.io/badge/Engine-NeXAS-purple?style=flat-square" alt="Engine">
    <img src="https://img.shields.io/badge/Status-Active-success?style=flat-square" alt="Status">
  </p>
</div>

---

> Huge thanks to [kdw-code](https://github.com/kdw-code) for leading me into reverse engineering and for his massive contributions. This project wouldn't exist without him.

[中文说明](README_zh.md)

---

## Overview

NeXAS_DX is a Windows toolkit for NeXAS games from GIGA / 戯画 and Entergram. The JavaFX desktop app converts game files to and from JSON and edits BALDR SKY DiveX stages. The repository also contains a separate character porting workflow for JINKI, BALDR HEART EXE and BALDR FORCE EXE.

- [Windows releases](https://github.com/Karaik/NeXAS_DX/releases) · [Workspace guide](docs/workspace.md) · [Documentation index](docs/README.md)
- [Player guide](docs/project-deep-dive/bhe-playable-rework/玩家指南.md) · [Build a MOD](tools/bfe_delivery/README.md) · [Verification results](docs/project-deep-dive/bhe-playable-rework/pipeline-performance-20261215.md)

## Desktop tools

- **Workspace** scans one directory. Parse a file to JSON, edit a copy and regenerate the binary. Keep the original extension in names such as `Kou.waz.json`.
- **Hell Script** opens a BSDX resource directory. Edit stage metadata, select a map and enemy slots, or work on the embedded BIN script. This editor writes to `mod/` and has its own `Package Update4.pac` command.
- **BIN editor** provides ASM and Pseudo modes. Keep the accompanying script data and hidden metadata needed for [compilation](docs/bin-pseudo-editor.md).

The `BSDX Resources` tab is a placeholder. This [earlier Workspace screenshot](docimages/image-20251215145506259.png) shows the file tree and conversion controls before the mode bar was added.

## Formats in Workspace

| Engine | Parse | Generate |
| --- | --- | --- |
| BSDX · BALDR SKY DiveX | `.waz` `.mek` `.spm` `.grp` `.bin` `.dat` | Same six formats |
| BHE · BALDR HEART EXE | `.waz` `.mek` `.spm` `.grp` | `.spm` `.grp` |
| BFE · BALDR FORCE EXE | `.waz` `.cpu` `.grp` and named DAT, SPR and MZX files | Same supported files |
| CLARIAS | `.dat` `.mek` `.grp` | Same three formats |
| KINGDOM | `.tfn` parser exists, directory scanning has a known limitation | Unavailable |

BFE matches `Tama.dat`, `EquipmentInfo.dat`, `Tooru.dat`, `Tooru2.dat`, `Tooru.spr` and `Tooru.mzx` by filename. The [format notes](docs/workspace.md) distinguish GUI support from service-level codecs such as BSDX and BHE maps. Sample coverage varies by title and file variant.

## Quick start

1. Download a [Windows build](https://github.com/Karaik/NeXAS_DX/releases) or run `com.giga.nexas.MainApplication` from the Maven project.
2. Select **Engine** and **Workspace**. For a first conversion point **Input** to `src/main/resources/game/bsdx/waz`.
3. Clear **Lock output path** and select a separate **Output** directory. Select `Kou.waz` and press **Parse selected**.
4. To rebuild, point **Input** to the JSON directory, choose a separate binary output and use **Generate selected**. Keep `extensionName` and retain a backup of the source.

### Build from source

The current [POM](pom.xml) targets JDK 17, JavaFX 21 for Windows and Maven 3.9+. For local Windows packaging, set `JAVA_HOME` to a JDK with the JavaFX modules used by JavaPackager. Run in PowerShell.

```powershell
git clone --branch develop https://github.com/Karaik/NeXAS_DX.git
cd NeXAS_DX
mvn "-Dmaven.repo.local=$PWD\.mvn\repository" compile
```

To build the shaded JAR and Windows distribution, run the following command separately.

```powershell
mvn "-Dmaven.repo.local=$PWD\.mvn\repository" "-Dmaven.test.skip=true" "-Dpackager.jdk=$env:JAVA_HOME" package
```

The current JAR name is `target/NeXAS_DX-1.2.0-FULL.jar`. Windows packaging uses the name `NeXASConverter`. **Avoid `mvn clean` when `target` holds your only copy of the playable build, local edits or MOD ZIP.**

## Character porting

The source workflow builds JINKI V2 → ten BHE characters → Tooru → three BFE batches. The roster includes 20 imported machines. Prepare the [local source data](tools/bfe_source/README.md) and [build inputs](tools/bfe_delivery/README.md) first. The desktop JAR alone cannot run these stages.

```powershell
./tools/Invoke-ModPipeline.ps1
```

To compare a rebuild with an existing installed release, add `-VerifyInstalled`. To resume, use a stage such as `-From Sou` or `-From Eight`. A single actor can be exported from a named installation with `-Actor Tsukuyomi`. [Build and delivery instructions](tools/bfe_delivery/README.md) cover candidate output, both voice banks and the six-file ZIP. Building does not install or upload a release.

## Source map

| Area | Entry point |
| --- | --- |
| Desktop | [MainApplication](src/main/java/com/giga/nexas/MainApplication.java) · [MainView.fxml](src/main/resources/fxml/MainView.fxml) |
| Codecs | [DTOs and parsers](src/main/java/com/giga/nexas/dto/AGENT.md) · [Services](src/main/java/com/giga/nexas/service) |
| Porting logic | [JINKI V2](src/main/java/com/giga/nexas/transfer/jinki2bsdx/v2/structure-overview.md) · [BHE](src/main/java/com/giga/nexas/transfer/bhe2bsdx/README.md) · [BFE](src/main/java/com/giga/nexas/transfer/bfe2bsdx) |
| Orchestration | [PowerShell](tools/Invoke-ModPipeline.ps1) · [JUnit runner](src/test/java/com/giga/nexas/bhe2bsdx/byJinki/TestModPipeline.java) · [Python delivery tools](tools/bfe_delivery) |

## License

The project code is available under the [MIT License](LICENSE). Game data and third-party material remain subject to their respective rights and licenses.
