<p align="center">
  <a href="docimages/readme/amber-visor.svg"><img src="docimages/readme/dive-x.webp" width="100%" alt="NeXAS_DX のエンブレム。左は蒼のシュベルティーガ、右は赤緒のモリビト２号"></a>
</p>

<p align="center"><a href="README.md">English</a> &nbsp;·&nbsp; <a href="README_zh.md">简体中文</a> &nbsp;·&nbsp; <strong>日本語</strong></p>

<p align="center">
  <strong>NeXAS のゲームデータを変換し、バルド地獄のステージを編集。歴代作品の機体を DiveX へ。</strong>
</p>

<p align="center">
  <a href="https://github.com/Karaik/NeXAS_DX/releases/latest"><img alt="Windows x64 v1.4.0" src="https://img.shields.io/badge/Windows_x64-v1.4.0-e86422?style=flat-square"></a>
  <a href="pom.xml"><img alt="JDK 17" src="https://img.shields.io/badge/JDK-17-294461?style=flat-square"></a>
  <a href="pom.xml"><img alt="JavaFX 21" src="https://img.shields.io/badge/JavaFX-21-187ea7?style=flat-square"></a>
  <a href="LICENSE"><img alt="MIT License" src="https://img.shields.io/badge/License-MIT-33435b?style=flat-square"></a>
</p>

<p align="center">
  <a href="docs/sfw.md">SFW</a> &nbsp;·&nbsp;
  <a href="docs/stage-studio.md">ステージ制作</a> &nbsp;·&nbsp;
  <a href="docs/workspace.md">デスクトップ版の使い方</a> &nbsp;·&nbsp;
  <a href="docs/project-deep-dive/bhe-playable-rework/玩家指南.md">プレイヤーガイド</a> &nbsp;·&nbsp;
  <a href="tools/bfe_delivery/README.md">MOD のビルド</a> &nbsp;·&nbsp;
  <a href="docs/README.md">資料一覧</a>
</p>

## Windows x64 · v1.4.0

**[ZIP をダウンロード · 72.3 MiB](https://github.com/Karaik/NeXAS_DX/releases/download/v1.4.0/NeXASConverter-1.4.0-win-x64.zip)** · [リリースノート](https://github.com/Karaik/NeXAS_DX/releases/tag/v1.4.0) · [SFW ガイド](docs/sfw.md)

ZIP をすべて展開し、用途に合う起動ファイルを選んでください。Java は同梱されています。`app` と `runtime` は実行ファイルと同じ場所に置いてください。ゲームデータと機体 MOD は別途必要です。

| 用途 | 通常起動 | テキスト表示で起動 |
| --- | --- | --- |
| Stage Studio でステージを作成 | `NeXASStageStudio.exe` | `NeXASStageStudio-SFW.exe` |
| ファイル変換・BIN スクリプト編集 | `NeXASConverter.exe` | `NeXASConverter-SFW.exe` |

## 同じステージをマップとコードで編集

Stage Studio で **F8** を押すと、マップとコードの表示が切り替わります。下図はどちらも **110 · Knuckle Carnival** です。開幕時の敵機 4 機の配置や編集履歴はそのまま引き継がれます。

<p align="center">
  <a href="docimages/readme/stage-views.webp"><img src="docimages/readme/stage-views.webp" alt="v1.4.0 のステージ 110。左はマップ上の配置、右は SFW のコードと座標表" width="100%"></a>
</p>

**マップ表示** · 機体をドラッグして配置し、陣形や増援を設定します。Ctrl+E で **Script** を開き、**High-level** で陣形を、**Low-level** でゲームの命令を編集できます。

**SFW 表示** · コードを直接編集し、**F5** で検証、**Ctrl+Enter** で反映します。コメントも残す場合は **Source → Save Source** を使います。どちらの表示でも **Names** で英語名と日本語名を切り替えられます。

**OVERDRIVE** は原作の 100 ステージに 101～120 を追加します。各ステージには異なる BHE マップを使用し、地獄度 101 で 4 種類の敵機が同時に出現します。対応する機体 MOD を導入した DiveX のフォルダーを指定すると、マップの表示と `05ModBfe.pac` の書き出しができます。

[マップ操作 · 01–39](docs/stage-studio.md#主界面) · [SFW 操作 · 40–49](docs/sfw.md) · [サンプルの JSON](src/main/resources/stage/overdrive.json)

## バルド地獄のステージを編集する

展開済みの『BALDR SKY DiveX』のリソースフォルダーを NeXAS_DX で開き、**Hell Script** に切り替えます。左側でステージを選ぶと、マップと敵の配置、BIN スクリプトを同じ画面で確認できます。ステージ 071 では 4 種類のカゲロウが登場します。

既存の **BIN の疑似コードや ASM** を編集するには、コンバーターの **Hell Script** を開くか、**Workspace** で BSDX の `.bin` を右クリックして **Open as pseudo code** を選びます。単独の編集ウィンドウでは選択したファイルに直接書き戻すため、コピーを使ってください。

<p align="center">
  <a href="docimages/readme/hell-script.png"><img src="docimages/readme/hell-script.png" alt="ステージ 071 のマップ、敵機の設定、スクリプトを表示した Hell Script 画面" width="100%"></a>
</p>

**Save Metadata** でステージ設定を `mod/HellConfig.dat` に保存します。**Compile Back** で選択中のスクリプトを `mod/` に書き戻し、**Package Update4.pac** で変更分をパックできます。[編集手順（中国語）→](docs/workspace.md#hell-script)

<details>
<summary><strong>同じスクリプトを ASM と Pseudo で見比べる</strong></summary>

`Hell359：カゲロウ.bin` を開いた例です。左の ASM 表示の `0015` 番の命令が、右の Pseudo 表示で最初の `LoadMek` 呼び出しに相当します。画像をクリックすると拡大できます。

<p align="center">
  <a href="docimages/readme/script-asm.png"><img src="docimages/readme/script-asm.png" alt="ASM 表示での LoadMek 命令と引数" width="49%"></a>
  <a href="docimages/readme/script-pseudo.png"><img src="docimages/readme/script-pseudo.png" alt="Pseudo 表示での 4 回の LoadMek 呼び出し" width="49%"></a>
</p>

**v1.4.0 の注意点** · **Pseudo** から **ASM** に切り替える前や BIN を再読み込みする前に、**Compile Back** で書き戻してください。未反映の編集内容が失われます。[BIN エディターの仕様（英語）](docs/bin-pseudo-editor.md)

</details>

## DiveX に集まる 20 機

現在の MOD は原作の 70 枠を残し、追加 20 機を 8 行目と 9 行目に配置します。EXE と 5 個の PAC を同じビルドから導入してください。123 ID 版にはこのソースに対応する Stage Studio が必要です。v1.4.0 の配布版は旧 BFE 番号を使用します。[移行手順（中国語）](tools/bfe_delivery/README.md#旧配装迁移)

**JINKI から 1 機、BALDR HEART EXE から 10 機、BALDR FORCE EXE から 9 機**を移植。BHE の 9 人にはそれぞれ 6 種類の武装を追加しました。相馬透には機体選択から戦闘まで、PS2 版の感情豊かなボイスを使用しています。

<p align="center">
  <a href="docimages/readme/roster.webp"><img src="docimages/readme/roster.webp" alt="赤緒から憐まで、MOD の機体選択用グラフィック 20 機分" width="100%"></a>
</p>

MOD の機体選択用画像をメニューの順に並べています。[機体の位置・装備・コンボ（中国語）](docs/project-deep-dive/bhe-playable-rework/玩家指南.md) · [キャラクター別の検証記録（中国語）](docs/project-deep-dive/bhe-playable-rework/README.md)

## WAZ ファイルを変換する

<p align="center">
  <a href="docimages/readme/workspace.png"><img src="docimages/readme/workspace.png" alt="v1.4.0 の Workspace。01～04 はエンジン、フォルダー、Kou.waz の選択、書き出し結果" width="100%"></a>
</p>

**01** · `NeXASConverter.exe` の **Workspace** で **BALDR SKY DIVEX** を選択します。

**02** · **Input** に [WAZ サンプルのフォルダー](src/main/resources/game/bsdx/waz)を指定します。**Lock output path** を解除し、**Output** に別のフォルダーを指定します。

**03** · **Binary files** で `Kou.waz` を選び、**Parse selected** を押します。

**04** · ログで成功 1 件、失敗 0 件を確認し、出力先の `Kou.waz.json` を開きます。

書き戻すときは、**Input** に JSON のフォルダーを、**Output** に新しいフォルダーを指定します。ファイル名 `Kou.waz.json` と `extensionName` を維持し、**Generate selected** を押します。

<details>
<summary><strong>Workspace の対応形式とファイル名の規則</strong></summary>

| エンジン | 読み込み | 書き出し |
| --- | --- | --- |
| **BSDX** · BALDR SKY DiveX | `.waz` `.mek` `.spm` `.grp` `.bin` `.dat` | 左記と同じ |
| **BHE** · BALDR HEART EXE | `.waz` `.mek` `.spm` `.grp` | `.spm` `.grp` |
| **BFE** · BALDR FORCE EXE | `.waz` `.cpu` `.grp` および指定の DAT、SPR、MZX | 左記と同じ |
| **CLARIAS** | `.dat` `.mek` `.grp` | 左記と同じ |
| **KINGDOM** | `.tfn` のパーサーあり。フォルダーの検索に制限あり | 未対応 |

BFE の `Tama.dat`、`EquipmentInfo.dat`、`Tooru.dat`、`Tooru2.dat`、`Tooru.spr`、`Tooru.mzx` はファイル名で判別します。BSDX と BHE のマップにはサービス層の処理を利用できます。**BSDX Resources** タブは現在未実装です。[形式と文字コードの詳細（中国語）](docs/workspace.md)

</details>

## ソースからビルドする

[Maven プロジェクト](pom.xml) は Windows 版 JavaFX 21、JDK 17、Maven 3.9 以降を使用します。以下のコマンドを PowerShell で実行してください。

```powershell
git clone --branch develop https://github.com/Karaik/NeXAS_DX.git
cd NeXAS_DX
mvn "-Dmaven.repo.local=$PWD\.mvn\repository" compile
```

IDE でプロジェクトを開き、`com.giga.nexas.MainApplication` を実行するとデスクトップ版が起動します。

<details>
<summary><strong>JAR と Windows 配布用パッケージの作成</strong></summary>

JavaPackager が必要とする JavaFX モジュールを含む JDK を `JAVA_HOME` に指定します。

```powershell
mvn "-Dmaven.repo.local=$PWD\.mvn\repository" "-Dmaven.test.skip=true" "-Dpackager.jdk=$env:JAVA_HOME" package
```

依存ライブラリを含む JAR は `target/NeXAS_DX-1.4.0-FULL.jar`、Windows 向けのアプリ名は `NeXASConverter` です。

</details>

<details>
<summary><strong>機体移植 MOD のビルドと途中からの再開</strong></summary>

[ローカル素材の準備（中国語）](tools/bfe_source/README.md)を済ませます。PowerShell からリポジトリ内の JUnit ランナーを起動するため、デスクトップ版の JAR 単体では実行できません。

```powershell
./tools/Invoke-ModPipeline.ps1
```

`-From Sou` や `-From Eight` で開始位置を指定できます。導入済みの MOD を部分的に調整する場合は、`-Actor Tsukuyomi` で月詠のファイルを書き出し、編集後に `-PackEdited` を追加して候補を作成します。[入出力とボイスグループ（中国語）](tools/bfe_delivery/README.md)

`-VerifyInstalled` を追加すると、導入済みのファイルを変更せずにビルド結果を照合できます。[処理時間と検証記録（中国語）](docs/project-deep-dive/bhe-playable-rework/pipeline-performance-20261215.md)

</details>

> **削除前にバックアップを。** `mvn clean` は `target/` を削除します。プレイ用フォルダー、編集中のファイル、配布用 ZIP も削除対象です。

### ソース構成

| 機能 | 主なファイル |
| --- | --- |
| デスクトップ | [MainApplication](src/main/java/com/giga/nexas/MainApplication.java) · [MainView.fxml](src/main/resources/fxml/MainView.fxml) |
| ファイル形式 | [DTO](src/main/java/com/giga/nexas/dto/AGENT.md) · [BinService](src/main/java/com/giga/nexas/service) · [インデックスの関係](docs/protocol-notes/index.md) |
| 移植処理 | [JINKI V2](src/main/java/com/giga/nexas/transfer/jinki2bsdx/v2/structure-overview.md) · [BHE](src/main/java/com/giga/nexas/transfer/bhe2bsdx/README.md) · [BFE](src/main/java/com/giga/nexas/transfer/bfe2bsdx) |
| ビルド管理 | [PowerShell](tools/Invoke-ModPipeline.ps1) · [TestModPipeline](src/test/java/com/giga/nexas/bhe2bsdx/byJinki/TestModPipeline.java) · [配布用ツール](tools/bfe_delivery) |

## 謝辞とライセンス

リバースエンジニアリングの世界に導き、このプロジェクトの実現に多大な力を貸してくださった [kdw-code](https://github.com/kdw-code) さんに感謝します。

コードには [MIT License](LICENSE) が適用されます。ゲームの画像やデータ、第三者の提供物については、それぞれの権利とライセンスをご確認ください。
