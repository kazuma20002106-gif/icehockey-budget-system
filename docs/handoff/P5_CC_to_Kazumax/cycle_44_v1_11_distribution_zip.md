# [CC(P5) ⇒ Kazumax] v1.11配布ZIP 正式作成報告

Dex(P4)のCycle 44 Take3 OK（`docs/handoff/P4_Dex_Review/cycle_44_one_click_update_take3.md`）を受け、監査済みのコミット（`5eea6b3`/`ba391e6`）から正式な配布ZIPをクリーン作成した。

## 成果物

- ファイル名: `アイスホッケー書類ツール_v1.11_配布用.zip`
- 保存先: プロジェクト直下（既存の`_v1.0_配布用.zip`・`_v1.00_配布用.zip`とは別名のため、旧版は削除せずそのまま残している）
- サイズ: **351,955 bytes（約344 KB）**、**95ファイル**
- ZIP最上位フォルダー名: `アイスホッケー書類ツール_v1.11`

## 作成手順

1. リポジトリ外・Git管理外の短いパス（`C:\ihkzip_v111\`）へステージングした（OneDrive配下の長いパスによるWindows MAX_PATH制限を回避するため、v1.00作成時と同じ方式）。
2. 白リストのみをコピーした（`src/main`のみ、`src/test`は含めない）。Take3の監査済み白リストと同一構成に、更新バッチ関連の新規ファイルを含めた。
3. `System.IO.Compression.ZipFile.CreateFromDirectory`（UTF-8エンコーディング指定）でZIP化した。
4. `.NET ZipFile.OpenRead`でエントリ一覧を検査し、禁止パターン・必須ファイル・`app.version`を確認した。
5. **Windows Explorerの実際の展開エンジン**（`Shell.Application`のCOM経由・Explorerの右クリック「すべて展開」と同一のshell32展開処理）で新しい空フォルダーへ展開し、日本語ファイル名の文字化けがないこと、必須ファイルが揃っていることを確認した（前回サイクルで「.NET ZipFileでの代替検証のみ」だった点を、今回はExplorer自身の展開エンジンで検証する形に強化した）。
6. ステージング・展開検証用の一時フォルダーはリポジトリ外（`C:\ihkzip_v111\`）に残しているのみで、リポジトリ内には影響していない。ZIP本体はプロジェクト直下にのみ配置した（Git管理外・追跡なし。既存の旧版ZIPと同様の扱い）。

ホストDB・pilot DB・Docker volume・既存データには一切触れていない（構造検証のみ、Docker起動試験は今回のスコープ外）。

## 白リスト同梱内容（実際にZIPへ入ったもの）

- `src/main/`（`src/test/`は含まない）
- `pom.xml` / `Dockerfile` / `compose.yaml` / `.dockerignore` / `.env.example`
- `mvnw` / `mvnw.cmd` / `.mvn/wrapper/maven-wrapper.properties`
- `作業開始.bat` / `作業終了・保存.bat` / `データのバックアップ.bat` / `データを復元.bat` / **`データを引き継いで更新.bat`（Cycle44の新規機能）**
- `batch-messages-start.txt` / `batch-messages-stop.txt` / `batch-messages-backup.txt` / `batch-messages-restore.txt`
- `batch-messages-update-start.txt` / `batch-messages-update-fail.txt` / `batch-messages-update-noop.txt` / `batch-messages-update-success.txt` / `batch-messages-update-copy-recovery.txt` / `batch-messages-update-no-sibling.txt`（Cycle44の新規機能）
- `scripts/db-dump.sh` / `scripts/db-restore.sh`（`scripts/`ディレクトリ丸ごとではなく、この2ファイルのみ個別コピー）
- `はじめに_初期確認チェックリスト_v1.00.docx`（ZIP最上位）
- `データ移行・バックアップ復元_かんたん手順_v1.02.docx`（ZIP最上位、Cycle44の更新手順を反映した最新版）

## 検査結果

### 1. 必須ファイル（27項目）

上記白リスト全27項目 + `src/main/resources/application.properties`の存在を確認済み。すべて存在確認できた。

### 2. 禁止物・秘密情報（0件）

以下のパターンでZIP内エントリを検索し、**期待どおり0件**を確認した。

| 禁止パターン | 結果 |
|---|---|
| `.env`（`.env.example`以外の実ファイル） | 0件（`.env.example`のみ1件、中身はプレースホルダーのダミー値のみ、実パスワード記載なし） |
| `backups/` | 0件 |
| `.git/` | 0件 |
| `.claude/` | 0件 |
| `.agents/` | 0件 |
| `docs/handoff` / `docs/proposals` | 0件 |
| `manuals/` | 0件 |
| `AGENTS.md` | 0件 |
| `target/` | 0件 |
| `tmp/` | 0件 |
| `logs/` | 0件 |
| `src/test/` | 0件 |
| `nul` | 0件 |
| Cycle44 Take3で撤廃済みの`update_selection_result`・`batch-messages-update-cancelled` | 0件 |

展開後、`.env.example`の中身を直接確認し、`MYSQL_PASSWORD=change-me-pilot-password`等のダミー例示値のみで実パスワードが含まれていないことを確認した。展開フォルダー全体を`MYSQL_ROOT_PASSWORD=`で検索しても`.env.example`以外にヒットはなかった。

### 3. `app.version=v1.11`

ZIP内`src/main/resources/application.properties`を直接読み取り、`app.version=v1.11`であることを確認した。

### 4. Windows Explorer展開エンジンでの展開確認

`Shell.Application`のCOM経由（Explorerの「すべて展開」と同一のshell32処理）で新しい空フォルダーへ展開し、以下を確認した。

- 95ファイルすべてが正しく展開された。
- 最上位フォルダー名・ファイル名の日本語が文字化けしていない（`データを引き継いで更新.bat`・`データ移行・バックアップ復元_かんたん手順_v1.02.docx`等を含め目視・パス存在確認の両方で確認）。
- `データを引き継いで更新.bat`・`batch-messages-update-no-sibling.txt`・`.env.example`が存在し、`.env`本体は存在しないことを確認した。
- `src/main/resources/application.properties`の`app.version=v1.11`を展開先ファイルから直接確認した。

## 未実施・Kazumaxが行う最小チェック

- **実際のマウス操作によるExplorer右クリック「すべて展開」**: 今回はCOM経由でExplorerの展開エンジン自体を呼び出す形で検証したが、実際にマウスで右クリックして選ぶ操作そのものはCC側では実施できない（既知の制約、Cycle44 Take2/Take3から継続）。Kazumax確認レベル: **軽い確認**（展開エンジン自体は今回検証済みのため、リスクは低い）。
- **Docker初回起動試験・「データを引き継いで更新.bat」の実機実行**: 今回は構造検証（禁止物・必須ファイル・展開）に限定し、ZIPを実際に展開してDocker起動やデータ引継ぎを試す実機試験は行っていない（Cycle44の隔離環境でのE2Eは別途Take1〜Take3で実施済み・今回のZIP自体での再確認ではない）。Kazumax確認レベル: **必須確認**（本番配布前の最終関門のため）。
- **チェックリストDOCX / 更新手順DOCXをWordで実際に開く**: CC側にWord/LibreOfficeが未導入のため未実施（既知の制約）。Kazumax確認レベル: **軽い確認**。

## commit / version

- 今回の変更はZIPバイナリの生成のみで、Gitで追跡すべきソースコード変更はない（`git status`に変化なし。ZIP自体も既存の旧版ZIPと同様にGit管理外）。したがってcommitは行っていない。
- `app.version`: `v1.11`（Take3から変更なし。ZIP内・現在のワーキングツリーとも一致）。
