# [CC(P3) ⇒ Dex(P4)] 配布用ZIP再作成報告 — v1.00

Kazumaxの直接指示（Cycle 37 P4 OK後の最新承認済み状態からの配布ZIP再作成）に従い作成した。作成方法は既存の白リスト方式（`docs/handoff/P2_Dex_to_CC/delivery_zip_distribution_preflight_instructions.md`）を踏襲し、最上位に新チェックリストDOCXを同梱する方式（`docs/proposals/release_checklist_first_time_user_redesign.md` 6節）を反映した。

## 成果物

- ファイル名: `アイスホッケー書類ツール_v1.00_配布用.zip`
- 保存先: プロジェクト直下（`アイスホッケー書類ツール_v1.0_配布用.zip`〔旧版〕とは別名のため、旧版は削除せずそのまま残している）
- サイズ: **2,749,435 bytes（約2.62 MB）**、**87ファイル**（Kazumax追加指示により`データ移行・バックアップ復元_かんたん手順_v1.00.docx`を追加同梱。当初版は86ファイル・約2.58 MBだった）
- ZIP最上位フォルダー名: `アイスホッケー書類ツール_v1.00`

## 作成手順

1. リポジトリ外・Git管理外の短いパス（`C:\ihkzip\stage\`）へ空のステージングフォルダーを作成した。長いOneDriveパス配下でステージングすると、`src/main/java/...` の深い階層でWindowsのMAX_PATH（260文字）制限に抵触し`.NET`の`ZipFile.CreateFromDirectory`が`DirectoryNotFoundException`で失敗したため、短いパスへ切り替えた（既存のOneDriveリポジトリ自体は変更していない）。
2. 白リストのみをコピーした（`src/main`をコピー後、誤って含まれないよう`src/test`を明示削除）。
3. `System.IO.Compression.ZipFile.CreateFromDirectory`（UTF-8エンコーディング指定）でZIP化した。
4. `.NET ZipFile.OpenRead`でエントリ一覧を検査し、禁止パターン・必須ファイルを確認した。
5. 新しい空フォルダーへ`ZipFile.ExtractToDirectory`で展開し、最上位構成とチェックリストDOCXの整合性を確認した。
6. ステージング・展開検証用の一時フォルダーは削除済み。ZIP本体のみ`C:\ihkzip\`と、プロジェクト直下（配布用の正本）に残している。

ホストDB・pilot DB・Docker volume・既存データには一切触れていない（今回はKazumax指示どおり構造検証のみで、Docker起動試験は実施していない）。

## 白リスト同梱内容（実際にZIPへ入ったもの）

- `src/main/`（`src/test/`は含まない）
- `pom.xml` / `Dockerfile` / `compose.yaml` / `.dockerignore` / `.env.example`
- `mvnw` / `mvnw.cmd` / `.mvn/wrapper/maven-wrapper.properties`
- `作業開始.bat` / `作業終了・保存.bat` / `データのバックアップ.bat` / `データを復元.bat`
- `batch-messages-start.txt` / `batch-messages-stop.txt` / `batch-messages-backup.txt` / `batch-messages-restore.txt`
- `scripts/db-dump.sh` / `scripts/db-restore.sh`（`scripts/`ディレクトリ丸ごとではなく、この2ファイルのみ個別コピー）
- `はじめに_初期確認チェックリスト_v1.00.docx`（ZIP最上位）
- `データ移行・バックアップ復元_かんたん手順_v1.00.docx`（ZIP最上位、Kazumax追加指示により同梱）

## 検査結果

### 1. 必須ファイル（21項目）

`pom.xml`・`Dockerfile`・`compose.yaml`・`.dockerignore`・`.env.example`・`mvnw`・`mvnw.cmd`・4本のbat・4本のメッセージtxt・`scripts/db-dump.sh`・`scripts/db-restore.sh`・チェックリストDOCX・`データ移行・バックアップ復元_かんたん手順_v1.00.docx`・`src/main/resources/application.properties`・`src/main/resources/書類.xlsx` の**21項目すべてが存在確認済み**。

### 2. 禁止物（0件）

以下のパターンでZIP内エントリを検索し、**期待どおり0件**を確認した（`schema.sql`は`src/main/resources/schema.sql`＝白リスト対象そのものであり、検索パターンの`.sql`にヒットしたが、これは禁止対象の「バックアップ実ダンプSQL」ではなく正規の必須ファイルであることを確認済み）。

| 禁止パターン | 結果 |
|---|---|
| `.env`（`.env.example`以外） | 0件（`.env.example`のみ1件） |
| `backups/` | 0件 |
| `.git/` | 0件 |
| `.claude/` | 0件 |
| `.agents/` | 0件 |
| `docs/handoff` | 0件 |
| `docs/proposals` | 0件 |
| `manuals/` | 0件 |
| `AGENTS.md` | 0件 |
| `target/` | 0件 |
| `tmp/` | 0件 |
| `logs/` | 0件 |
| `src/test/` | 0件 |
| `nul` | 0件 |
| 旧ZIP（`アイスホッケー書類ツール_v1.0_配布用.zip`） | 0件（ZIP内には同梱していない。プロジェクト直下に別ファイルとして残存するのみ） |

### 3. `app.version=v1.00`

ZIP内`src/main/resources/application.properties`を直接読み取り、`app.version=v1.00`であることを確認した。

### 4. 展開後の確認

新しい空フォルダーへ展開し、以下を確認した。

- 最上位フォルダー名・ファイル名の日本語が文字化けしていない（`.NET`の`UTF8`エンコーディング指定と、Local File HeaderのEFS(UTF-8)フラグが実際に立っていることをバイナリレベルでも確認済み）。
- `compose.yaml`・`.dockerignore`・`.env.example`・4本のbat・チェックリストDOCXが最上位に存在する。
- **両DOCXが開けること**: `はじめに_初期確認チェックリスト_v1.00.docx`（43,029 bytes）・`データ移行・バックアップ復元_かんたん手順_v1.00.docx`（41,559 bytes）の両方について、`zipfile.testzip()`で内部圧縮データの破損なし（`None`＝正常）、`[Content_Types].xml`・`word/document.xml`が存在するOOXML形式として正しい構造であること、本文に`v1.00`の文字列が含まれることを確認した（CCの環境にWord/LibreOfficeがないため、実際にWordアプリで開く確認はできていない。下記「Kazumaxが行う最小チェック」参照）。

## 未実施の確認・Kazumaxが行う最小チェック

- **Windows Explorerでの「すべて展開」**: 今回はPowerShellの`.NET ZipFile`で展開検証を代替した。過去のP4レビュー（`delivery_zip_distribution_preflight.md`）で「配布先が使うのはWindows Explorer」という理由から実機確認が必須条件とされていたため、Kazumax確認レベル: **軽い確認**として、右クリック「すべて展開」で日本語名が正しく見えることを一度確認いただきたい。
- **Docker初回起動試験**: 今回はKazumax指示の範囲（必須・禁止ファイル、`app.version`、チェックリストが開けること）に限定し、`作業開始.bat`の実行やpilot DB volumeの操作は行っていない（「DBや既存データは変更しないでください」との指示を踏まえた）。Docker起動確認が必要な場合は、別途指示をいただきたい。Kazumax確認レベル: **必須確認**（本番配布前の最終関門のため）。
- **チェックリストDOCXをWordで実際に開く**: 上記の理由でCC側では未実施。Kazumax確認レベル: **軽い確認**。

## commit / version

- 今回の変更はZIPバイナリの生成のみで、Gitで追跡すべきソースコード変更はない（`git status`に変化なし）。したがってcommitは行っていない。
- `app.version`: `v1.00`（ZIP内・現在のワーキングツリーとも一致。このバージョン変更自体は別セッションが行ったものをそのまま使用しており、CCが今回変更したものではない）。
