<p align="center">
  <a href="docimages/readme/amber-visor.svg"><img src="docimages/readme/dive-x.webp" width="100%" alt="NeXAS_DX のエンブレム。左は蒼のシュベルティーガ、右は赤緒のモリビト２号"></a>
</p>

<p align="center"><a href="README.md">English</a> &nbsp;·&nbsp; <a href="README_zh.md">简体中文</a> &nbsp;·&nbsp; <strong>日本語</strong></p>

<p align="center">
  <strong>NeXAS のゲームデータを変換し、バルド地獄のステージを編集。歴代作品の機体を DiveX へ。</strong>
</p>

<p align="center">
  <a href="https://github.com/Karaik/NeXAS_DX/releases/latest"><img alt="Windows x64 v1.5.0" src="https://img.shields.io/badge/Windows_x64-v1.5.0-e86422?style=flat-square"></a>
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

## Windows x64 · v1.5.0

**[ZIP をダウンロード · 52.7 MiB](https://github.com/Karaik/NeXAS_DX/releases/download/v1.5.0/NeXASConverter-1.5.0-win-x64.zip)** · [リリースノート](https://github.com/Karaik/NeXAS_DX/releases/tag/v1.5.0) · [SFW ガイド](docs/sfw.md)

ZIP をすべて展開し、用途に合う起動ファイルを選んでください。Java は同梱されています。`app` と `runtime` は実行ファイルと同じ場所に置いてください。ゲームデータと機体 MOD は別途必要です。

> **v1.5.0** はライトテーマで起動します。127 機の構成に対応し、全 50 ステージの OVERDRIVE プロジェクトを収録しています。**Project → Game Compatibility** でゲームの構成を確認できます。[性能比較とテスト結果](docs/desktop-performance.md) · [推奨装備の設定方法](docs/stage-studio.md#推荐配装)

| 用途 | 通常起動 | テキスト表示で起動 |
| --- | --- | --- |
| Stage Studio でステージを作成 | `NeXASStageStudio.exe` | `NeXASStageStudio-SFW.exe` |
| ファイル変換・BIN スクリプト編集 | `NeXASConverter.exe` | `NeXASConverter-SFW.exe` |

## 同じステージをマップとコードで編集

Stage Studio はライトテーマで開きます。**Dark** または **F7** で配色を、**F8** でマップとコードの表示を切り替えられます。下図はどちらも **110 · Knuckle Carnival** です。敵機の配置や編集履歴はそのまま引き継がれます。

<p align="center">
  <a href="docimages/readme/stage-views.webp"><img src="docimages/readme/stage-views.webp" alt="v1.5.0 のステージ 110。左はライトテーマのマップ、右はダークテーマの SFW と座標表" width="100%"></a>
</p>

**マップ表示** · 機体をドラッグして配置し、陣形や増援を設定します。Ctrl+E で **Script** を開き、**High-level** で陣形を、**Low-level** でゲームの命令を編集できます。

**SFW 表示** · コードを直接編集し、**F5** で検証、**Ctrl+Enter** で反映します。コメントも残す場合は **Source → Save Source** を使います。どちらの表示でも **Names** で英語名と日本語名を切り替えられます。

**NIGHTMARE（ソース版）** では、原作の 100 ステージに 156 ステージを追加しました。対応する工房の **Project → Load NIGHTMARE · 101–256** から開けます。168 は BHE の「永 遠 の 悪 夢」、180・194・200 は DX の「悪夢」三部作のアレンジです。開幕時は敵の初期配置に合わせてカメラが動き、離れた部隊は順に映します。

201～256 の地獄度はすべて **∞** です。うち 51 ステージでは先発 4 機に加え、撃破のたびに控えの 4 機が 1 機ずつ登場します。**213・217・229・230・235** は PS2 版の地獄 13・17・29・30・35 に対応し、原作のマップと楽曲を使います。213 の 5 機目は増援として登場します。

**[BsdxMechMods v3](https://github.com/johalon/BsdxMechMods/releases/tag/v3.0.0)** の調整を透、ゲンハ、リバイアサン 2 機に反映し、赤緒の初期装備も更新しました。地獄 235 は v3 の 111 に合わせた配置と AI です。雪希の代役は引き続きひよりんです。機体数は 127、選択枠は 94 のままです。本プロジェクトの 6 ファイルをセットで使ってください。外部 DLL は不要です。[ビルド手順](tools/bfe_source/README.md#bsdxmechmods-v3)

[NIGHTMARE プロジェクト](src/main/resources/stage/nightmare.json) · [ステージ一覧](docs/project-deep-dive/bhe-playable-rework/nightmare-stages.md) · [BFE のマップと楽曲](docs/project-deep-dive/bhe-playable-rework/nightmare-bfe-media.md) · [OVERDRIVE サンプル](src/main/resources/stage/overdrive.json)

[マップ操作 · 01–39](docs/stage-studio.md#主界面) · [SFW 操作 · 40–49](docs/sfw.md)

## バルド地獄のステージを編集する

**Hell Script** を開き、展開済みの『BALDR SKY DiveX』のリソースを選びます。画面の選択行は **014** です。**Stage** でマップとステージ情報を、**Enemies** で選択画面の敵機欄を確認できます。右側で `Hell100：ノイ.bin` を編集します。

既存の **BIN の疑似コードや ASM** を編集するには、コンバーターの **Hell Script** を開くか、**Workspace** で BSDX の `.bin` を右クリックして **Open as pseudo code** を選びます。単独の編集ウィンドウでは選択したファイルに直接書き戻すため、コピーを使ってください。

<p align="center">
  <a href="docimages/readme/hell-script.png"><img src="docimages/readme/hell-script.png" alt="Hell Script の 014 行、マップ 45、ステージ情報とスクリプト" width="100%"></a>
</p>

**Save Metadata** でステージ設定を `mod/HellConfig.dat` に保存します。**Compile Back** で選択中のスクリプトを `mod/` に書き戻し、**Package Update4.pac** で変更分をパックできます。[編集手順（中国語）→](docs/workspace.md#hell-script)

<details>
<summary><strong>同じスクリプトを ASM と Pseudo で見比べる</strong></summary>

どちらも `Hell100：ノイ.bin` を開いた画面です。左の ASM で複数の命令に分かれた引数が、右の Pseudo では 1 回の `LoadMek` 呼び出しにまとまります。画像をクリックすると拡大できます。

<p align="center">
  <a href="docimages/readme/script-asm.png"><img src="docimages/readme/script-asm.png" alt="Hell100 の ASM 命令とオペランド" width="49%"></a>
  <a href="docimages/readme/script-pseudo.png"><img src="docimages/readme/script-pseudo.png" alt="Hell100 で LoadMek を選択した Pseudo 表示" width="49%"></a>
</p>

**Pseudo / ASM** の切り替え、再読み込み、ウィンドウを閉じる操作の前に、未保存の編集内容をどう扱うか確認できます。コンパイルに失敗しても編集中のテキストは残ります。[BIN エディターの使い方とショートカット](docs/bin-pseudo-editor.md)

</details>

## 機体選択の 2 ページ目に 24 機を追加

**01 DX** は従来の 70 枠、**02 EXTRA** は追加の 24 枠です。キーボードやゲームパッドで 7 行目から下に進むと次のページに移ります。Page Up / Page Down、マウスホイール、パイロット名の上にあるタブでも切り替えられます。 [ゲーム内の切り替えタブ](docimages/readme/guide/pages.webp)

原作の 103 機に、**JINKI から 1 機、BALDR HEART EXE から 10 機、BALDR FORCE EXE から 13 機**を追加しました。PS2 版の隠しキャラクター、やかま進藤・清香・まじかるひよりん・ファウは 2 ページ目の 3 行目です。追加機体にはすべて標準の CPU 設定があります。金色のバイザーが目印の MOD 版 EXE と、同じビルドの PAC 5 個をお使いください。[旧設定の移行（中国語）](tools/bfe_delivery/README.md#旧配装迁移)

**機能拡張 → 戦闘関連 → 自機の早期退場** は初期設定で ON です。耐久力が 0 になった自機は、追撃を待たずに退場します。「オーバーキラー」の設定とは独立しています。[操作画面](docimages/readme/guide/early-exit.webp) · [武装テスト](docs/project-deep-dive/bhe-playable-rework/README.md#武装预览实测)

**バルド地獄とサバイバル**には、コインで購入できる機能拡張を 4 項目追加しました。すべて有効にすると、自機の耐久力は 2,000 から 4,000 に、ブースターは 4 個から 6 個になります。通常のサバイバルには敵機 24 機とマップ 119 枚を追加し、ES は変更していません。BHE の全 114 マップで[レーダーマップ](docimages/readme/guide/radar.webp)を表示できます。PS2 版の 5 マップは選択画面のサムネイルのみです。

**戦闘カメラ**　「機能拡張 → 戦闘関連」で「戦闘カメラ距離」を有効にし、「ワイド」か「超ワイド」を選びます。「空中の自機追従」は単独でも使えます。どちらも OFF にすると通常のカメラに戻ります。コインで購入できる追加項目は「耐久力ブロック」と「ブースター」の末尾にあります。[操作ガイド（中国語）](docs/project-deep-dive/bhe-playable-rework/玩家指南.md#战斗镜头与空中追踪)

**更新前にセーブデータをバックアップしてください。** MOD の 6 ファイルは必ずまとめて更新してください。マップ履歴は 514 件、プレイヤー機の兵装枠は各 256 件です。旧版に戻す際にはセーブデータも元に戻してください。[蒼の全 213 兵装と FEI 36 種](docs/project-deep-dive/bhe-playable-rework/玩家指南.md#瀧沢-蒼--シュベルティーガ)

<p align="center">
  <a href="docimages/readme/roster.webp"><img src="docimages/readme/roster.webp" alt="赤緒からファウまで、追加機体 24 機の選択順と機体 ID" width="100%"></a>
</p>

MOD の機体選択用画像をメニューの順に並べています。[機体の位置・装備・コンボ（中国語）](docs/project-deep-dive/bhe-playable-rework/玩家指南.md) · [キャラクター別の検証記録（中国語）](docs/project-deep-dive/bhe-playable-rework/README.md)

## WAZ ファイルを変換する

<p align="center">
  <a href="docimages/readme/workspace.png"><img src="docimages/readme/workspace.png" alt="v1.5.0 の Workspace。01～04 はエンジン、フォルダー、Kou.waz の選択、書き出し結果" width="100%"></a>
</p>

**01** · `NeXASConverter.exe` の **Workspace** で **BALDR SKY DIVEX** を選択します。

**02** · **Input** に [WAZ サンプルのフォルダー](src/main/resources/game/bsdx/waz)を指定します。**Lock output path** を解除し、**Output** に別のフォルダーを指定します。

**03** · WAZ カードで `Kou.waz` を選び、**Parse selected** を押します。

**04** · **Activity** に **1 converted** と表示されたら、出力先で `Kou.waz.json` を確認します。

書き戻すときは、**Input** に JSON のフォルダーを、**Output** に新しいフォルダーを指定します。ファイル名 `Kou.waz.json` と `extensionName` を維持し、**Generate selected** を押します。

<details>
<summary><strong>Workspace の対応形式とファイル名の規則</strong></summary>

| エンジン | 読み込み | 書き出し |
| --- | --- | --- |
| **BSDX** · BALDR SKY DiveX | `.waz` `.mek` `.spm` `.grp` `.bin` `.dat` | 左記と同じ。ただし `__GLOBAL.bin` は読み取り専用 |
| **BHE** · BALDR HEART EXE | `.waz` `.mek` `.spm` `.grp` | `.spm` `.grp` |
| **BFE** · BALDR FORCE EXE | `.waz` `.cpu` `.grp` および指定の DAT、SPR、MZX | 左記と同じ |
| **CLARIAS** | `.dat` `.mek` `.grp` | 左記と同じ |
| **KINGDOM** | `.tfn` | 読み取り専用 |

BFE では `Tama.dat`、`EquipmentInfo.dat`、`Tooru.dat`、`Tooru2.dat`、`Tooru.spr`、`Tooru.mzx` をファイル名で判別します。日本語版は `windows-31j`、検証した簡体字中国語版のファイルは `GBK` を使用します。書き戻すときも同じ文字コードを選んでください。[フォルダー、対応形式、制約](docs/workspace.md)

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
<summary><strong>Windows 用ランチャー 4 本を作成する</strong></summary>

`JAVA_HOME` には JavaFX を含む JDK 17 を指定してください。PowerShell 7 と Python 3.11 以降を使用し、コミット済みのソースから新しい出力先にビルドします。

```powershell
python -B tools/desktop_checks/build_image.py --out target/desktop-release
```

出力先は `target/desktop-release/NeXASConverter` です。配布前の確認には[パッケージと動作の検証手順](tools/desktop_checks/README.md)を使用できます。

</details>

<details>
<summary><strong>機体移植 MOD のビルドと途中からの再開</strong></summary>

[ローカル素材の準備（中国語）](tools/bfe_source/README.md)を済ませます。PowerShell からメインの Java ソースをコンパイルし、MOD パイプラインを直接起動します。デスクトップ版は別の入口を使います。Maven のキャッシュが揃っていれば `-Offline` を指定できます。

```powershell
./tools/Invoke-ModPipeline.ps1
```

`-From Sou` や `-From Neko` で開始位置を指定できます。導入済みの MOD を部分的に調整する場合は、`-Actor Tsukuyomi` で月詠のファイルを書き出し、編集後に `-PackEdited` を追加して候補を作成します。[入出力とボイスグループ（中国語）](tools/bfe_delivery/README.md)

`-VerifyInstalled` を追加すると、導入済みのファイルを変更せずにビルド結果を照合できます。[処理時間と検証記録（中国語）](docs/project-deep-dive/bhe-playable-rework/pipeline-performance-20261215.md)

</details>

> **削除前にバックアップを。** `mvn clean` は `target/` を削除します。プレイ用フォルダー、編集中のファイル、配布用 ZIP も削除対象です。

### ソース構成

| 機能 | 主なファイル |
| --- | --- |
| デスクトップ | [MainApplication](src/main/java/com/giga/nexas/MainApplication.java) · [MainView.fxml](src/main/resources/fxml/MainView.fxml) |
| ファイル形式 | [DTO](src/main/java/com/giga/nexas/dto/AGENT.md) · [BinService](src/main/java/com/giga/nexas/service) · [インデックスの関係](docs/protocol-notes/index.md) |
| 移植処理 | [JINKI V2](src/main/java/com/giga/nexas/transfer/jinki2bsdx/v2/structure-overview.md) · [BHE](src/main/java/com/giga/nexas/transfer/bhe2bsdx/README.md) · [BFE](src/main/java/com/giga/nexas/transfer/bfe2bsdx) |
| ビルド管理 | [PowerShell](tools/Invoke-ModPipeline.ps1) · [ModPipeline](src/main/java/com/giga/nexas/transfer/pipeline/ModPipeline.java) · [構成と保守（中国語）](docs/mod-architecture.md) · [配布用ツール](tools/bfe_delivery) |

## 謝辞とライセンス

リバースエンジニアリングの世界に導き、このプロジェクトの実現に多大な力を貸してくださった [kdw-code](https://github.com/kdw-code) さんに感謝します。

コードには [MIT License](LICENSE) が適用されます。ゲームの画像やデータ、第三者の提供物については、それぞれの権利とライセンスをご確認ください。
