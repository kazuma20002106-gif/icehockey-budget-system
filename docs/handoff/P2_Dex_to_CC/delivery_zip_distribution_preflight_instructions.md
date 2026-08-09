# 配布用 ZIP 事前監査・作成指示書

**担当**: CC (P3)  
**判定**: 条件付き承認（下記の白リスト方式へ修正後に作成してよい）  
**対象**: v1.0 の、既知の依頼主PC・テストPCへの個別配布用 ZIP  
**本指示書の目的**: 本物DB・秘密情報・開発記録を入れず、Dockerで初回起動できる小容量の配布物を作る。

## 1. P2 結論

Air案のうち、`tmp/`、`target/`、`.git/`、`.env` 等を除く判断は正しい。一方で、`docs/`、`manuals/`、`AGENTS.md` を丸ごと同梱する案は採用しない。

理由は二つある。

1. `docs/handoff/` には開発中の経緯・障害報告・内部運用資料があり、利用者の起動には不要である。過去に秘密情報を扱った記録もあるため、配布物へ混ぜない。
2. 利用者に必要なのは「どう起動・終了するか」と「初回確認表」であり、AI向けの `AGENTS.md`、開発者向け `manuals/`、旧版のチェックリストは混乱の元になる。

したがって、既存フォルダーを除外しながらZIP化せず、**空の配布ステージングフォルダーへ白リストだけをコピーしてからZIP化する**。これが欠け物・混入物を最も確実に防ぐ。

## 2. 配布物へ入れるもの（白リスト）

ZIPの最上位フォルダー名は `アイスホッケー書類ツール_v1.0` とする。

| 配布先のパス | コピー元 | 理由 |
|---|---|---|
| `src/main/` | `src/main/` | Java、画面、Excel雛形を含む実行に必要な本体。`src/test/` は不要。 |
| `pom.xml` | 同名 | Docker build の必須入力。 |
| `Dockerfile` | 同名 | アプリイメージの作成に必須。 |
| `compose.yaml` | 同名 | 隔離MySQLとアプリを起動する必須設定。 |
| `.dockerignore` | 同名 | Docker build contextから不要・秘密のファイルを外すため必須。Air案への追加必須項目。 |
| `.env.example` | 同名 | `作業開始.bat` が `.env` 不在時にコピーする種。 |
| `作業開始.bat` / `作業終了・保存.bat` | 同名 | 利用者の開始・安全な終了導線。 |
| `batch-messages-start.txt` / `batch-messages-stop.txt` | 同名 | バッチの案内表示。 |
| `データのバックアップ.bat` / `データを復元.bat` | 同名 | Cycle 29で追加したDBバックアップ・復元導線。 |
| `batch-messages-backup.txt` / `batch-messages-restore.txt` | 同名 | 上記バッチの案内表示（CP932）。 |
| `scripts/db-dump.sh` / `scripts/db-restore.sh` | 同名 | 上記バッチが実行時に`docker compose cp`でコンテナへ送る必須スクリプト。この2ファイルだけを`scripts/`から個別コピーする（`scripts/`フォルダーごとの同梱ではない）。 |
| `mvnw` / `mvnw.cmd` / `.mvn/` | 同名 | Docker実行だけには不要だが、Maven Wrapperを残すという配布方針なら同梱可。 |
| `配布説明/はじめに.txt` | 新規作成 | 初回起動の前提・手順・問い合わせ時に渡す情報を一枚にまとめる。 |
| `配布説明/配布先PC_初回確認チェックリスト_v1.3_GoogleDocs取込用.docx` | プロジェクト直下の正本 | 配布先の確認用。正本はこれ1件だけに限定する。 |

`DOCKER_QUICKSTART.md` は、現状では「ローカル試運転版」「外部共有しない」と読める表現が残っており、今回の個別配布の説明と矛盾する。**現状のまま同梱しない**。必要なら後続作業で、上記の `配布説明/はじめに.txt` を利用者向けに新設する。

## 3. 配布物から必ず外すもの

以下は、フォルダー・ファイル・サブフォルダーを問わず配布ステージングへコピーしない。

- `.env`、`.env.*`（ただし `.env.example` のみ許可）
- `.git/`、`.claude/`、`.agents/`、`.cursorrules`、`CLAUDE.md`、IDE設定
- `docs/handoff/`、`docs/proposals/`、`manuals/`、`AGENTS.md`、`HELP.md`
- `tmp/`、`tmp_cycle12_check/`、`test_unzip/`、`target/`、`logs/`
- `*.log`、`app_run*`、`startup_test.log`、`nul`
- `scripts/`は丸ごと禁止（ただし`db-dump.sh`・`db-restore.sh`の2ファイルだけは上記白リストの個別例外としてコピーする。他の開発用script（`generate_code.py`、`generate_mappers.py`等）は同梱しない）
- `generate_code.py`、`generate_mappers.py`、`予算システム起動.bat`
- `backups/`、`*.sql`（バックアップの実ダンプファイル）
- 旧版を含む、正本以外の `配布先PC_初回確認チェックリスト*.docx`

`nul` はWindowsの予約名に見える既存ファイルであり、ZIP展開時の事故を避けるため明示的に除外する。

## 4. .dockerignore との整合

`.dockerignore` はDocker image作成時に参照する除外表であり、ZIP作成時の除外表ではない。今回のZIPは白リスト作成にするため、両者を混同しない。

配布先に `.dockerignore` を含めることで、受領PCで `.env` が作られた後も、Docker build contextへ `.env` が渡らない。Dockerfileは `pom.xml` と `src/main/` だけをbuild stageにコピーする構成であり、最終イメージにもソース・資料・`.env` は残らない。

## 5. 受領PCで動くための前提（保証の境界）

このZIPだけでDocker Desktopそのものは配れない。受領PCで次を満たす必要がある。

1. Windows上で Docker Desktop と WSL2 が導入済みで、Docker Engineが起動できる。
2. 初回の `作業開始.bat` 実行時はインターネットへ接続できる。MySQL/Maven/JavaのDockerイメージやMaven依存関係を初回取得するためである。
3. ZIPを任意の書込み可能な短いパスへ展開する（例: `C:\IceHockeyBudget`）。OneDrive同期中のフォルダーや、極端に長いパスは避ける。

この条件下で、`作業開始.bat` は `.env` がなければ `.env.example` から新規作成し、既存の `.env` は上書きしない。DockerはホストDBではなくCompose内の `budget-pilot-db-data` volumeだけを使い、MySQLのホストポートも公開しない。終了バッチは `docker compose down` のみで、`-v` を付けないため通常終了ではデータを消さない。

**したがって「無条件の絶対稼働保証」ではなく、上記3前提を満たすことを確認した上での安全な起動保証とする。** オフラインで初回起動まで完結させる配布は、別途Docker imageを保存した大容量配布物が必要であり、今回の約5MB ZIPの範囲外である。

## 6. `はじめに.txt` に必ず書くこと

- このフォルダーは個別配布用。ZIPのまま開かず、先に展開する。
- Docker Desktopを起動できる状態にしてから `作業開始.bat` をダブルクリックする。
- 初回は数分かかることがあり、黒い画面を閉じずブラウザが自動で開くまで待つ。
- `.env` は最初の開始時に自動作成される。利用者はホストPC上のMySQLパスワードを入力・変更しない。
- 終了時は `作業終了・保存.bat` を使う。`docker compose down -v` は使わない。
- 画面が開かないときは黒い画面を閉じず、画面写真を管理者へ渡す。

## 7. CCの作成・検証手順

1. リポジトリー外またはGit管理外の一時場所に、空のステージングフォルダーを作る。既存の配布フォルダー・`.env`・DB volumeは削除も変更もしない。
2. 第2節の白リストだけをコピーし、`配布説明/はじめに.txt` を作成する。ZIP内部に余計な親フォルダーを増やさない。
3. `アイスホッケー書類ツール_v1.0_配布用.zip` を生成する。クラウド送付前にサイズを記録する（目標は数MB、上限を固定値として約束しない）。
4. ZIPの一覧を検査し、第3節の禁止名が0件であること、`.env` が0件で `.env.example` が1件であることを確認する。パスワード本文を出力・記録しない。
5. 新しい空フォルダーへZIPを展開して、最上位に `compose.yaml`、`.dockerignore`、`.env.example`、バッチ2本、`src/main/` があることを確認する。
6. Docker pilotで、展開直後に `.env` が存在しないことを確認後、`作業開始.bat` を実行する。HTTP 200到達・画面表示・`.env`自動作成を確認する。ホストDB接続・本物DB用のMaven実行は禁止。
7. テストデータを1件だけ入力し、`作業終了・保存.bat` → `作業開始.bat` で残っていることを確認する。検証後のpilot volume削除は、対象名・対象コンテナを明示してP4の許可を得るまで行わない。
8. 最終報告には、ZIPサイズ、禁止ファイル0件、展開後の構成、初回起動、再起動時のデータ保持、実行環境（Docker Desktop/Engine）だけを記録する。秘密値・`.env`内容は書かない。

## 8. 禁止事項

- ホストDB、ホストMySQL、既存の`.env`を読む・コピーする・変更すること。
- `git add .`、Git履歴の書換え、公開リポジトリー・コンテナレジストリーへのpush。
- 本番Excel・金額計算・Mapper・Java・テンプレートへの変更。
- 配布ZIPへ `docs/handoff`、内部マニュアル、全チェックリスト、ログ、DB dumpを入れること。

## 9a. Cycle 29追記（バックアップ／復元バッチ）

Cycle 29で追加した `データのバックアップ.bat`・`データを復元.bat`・`scripts/db-dump.sh`・`scripts/db-restore.sh`・`backups/`について、既存の白リスト・禁止リストへの影響を確認した。

**Take2（P4差し戻し対応、最終）**: 第2節の白リストへ、バックアップ／復元バッチ2本・案内メッセージ2本・必須スクリプト2本（計6ファイル）を追加した。バッチは実行時に`scripts/db-dump.sh`・`scripts/db-restore.sh`を`docker compose cp`でコンテナへ送るため必須であり、バッチだけを同梱してもこの2ファイルがなければ機能しない（Dex P4指摘）。第3節の禁止リストは、`scripts/`丸ごと禁止を維持しつつ、この2ファイルだけを個別例外としてコピーする方式へ変更した（他の開発用scriptは引き続き同梱しない）。

- `backups/`・`*.sql`（実ダンプファイル）は引き続き白リストに存在せず、禁止リストにも明記し、配布ZIPには含めない（`.gitignore`にも追加済み）。
- `.env`・`.env.*`（`.env.example`以外）も引き続き第3節の禁止リストのまま。
- 空ステージングでの構成確認結果は `docs/handoff/P3_CC_to_Dex/cycle_29_docker_backup_restore_take2.md` を参照。実際の配布ZIP（`アイスホッケー書類ツール_v1.0_配布用.zip`）の再作成は、Cycle 28の人手Excel確認完了後に行う（今回はステージング構成確認のみ）。

## 9. P2 受入判定

第2〜8節を満たしたときだけ、既知の依頼主本人または指定テストPCへの個別ZIP送付を許可する。受領PCの初回起動は、同梱の正本チェックリストをペンで確認してもらう。
