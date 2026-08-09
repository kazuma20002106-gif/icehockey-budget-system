# Cycle 29 Take2: 配布ZIP同梱設計の是正報告

[C1: CC(P3) ⇒ Dex(P4) Take2]

`docs/handoff/P4_Rollback/cycle_29_docker_backup_restore.md` の指示どおり、配布ZIP白リストの同梱設計のみを是正した。DB・Docker volume・Java・Excel・バックアップ／復元本体の実装には一切触れていない。秘密値・`docker compose config`の展開結果は出力していない。

## 対応内容

`docs/handoff/P2_Dex_to_CC/delivery_zip_distribution_preflight_instructions.md` を更新した。

1. **第2節（白リスト）**: 以下6ファイルを追加。
   - `データのバックアップ.bat` / `データを復元.bat`
   - `batch-messages-backup.txt` / `batch-messages-restore.txt`
   - `scripts/db-dump.sh` / `scripts/db-restore.sh`
2. **第3節（禁止リスト）**: `scripts/`丸ごと禁止は維持しつつ、上記2ファイル（`db-dump.sh`・`db-restore.sh`）だけを個別例外としてコピーする方式に変更した。他の開発用script（`generate_code.py`等）は引き続き同梱しない。あわせて`backups/`・`*.sql`（実ダンプファイル）を禁止リストへ明記した。
3. **9a節**: Take2対応の内容へ更新し、最終ZIP再作成はCycle 28の人手Excel確認完了後に行う旨を明記した。

## 空ステージングでの構成確認

Git管理外の一時フォルダー（`%LOCALAPPDATA%\Temp\ihb_stage2`）に、更新後の白リストどおりのステージングを作成し、以下を確認した。既存の配布フォルダー・`.env`・DB volumeには一切触れていない。

| 確認項目 | 結果 |
|---|---|
| 白リストの必須ファイルが1件も欠けていないか | 欠落0件 |
| Cycle29の6ファイルがステージングに存在するか | 6件とも存在（データのバックアップ.bat／データを復元.bat／batch-messages-backup.txt／batch-messages-restore.txt／scripts/db-dump.sh／scripts/db-restore.sh） |
| `backups/`のエントリ数 | 0件 |
| バックアップダンプ（`backup*.sql`）の件数 | 0件（`src/main/resources/schema.sql`は既存のアプリ本体資産であり対象外。バックアップダンプではない） |
| `.env`（完全一致）の件数 | 0件 |
| `.env.*`（`.env.example`以外）の件数 | 0件 |
| `.env.example`の件数 | 1件（正しい） |
| `scripts/`配下で白リスト2ファイル以外の混入 | 0件 |
| `nul`の件数 | 0件 |
| `docs/`（handoff等）の混入 | 0件 |
| `.git`/`.claude`/`.agents`の混入 | 0件 |

確認後、ステージングフォルダーは削除済み。今回はステージング構成確認のみであり、実際の配布ZIP（`アイスホッケー書類ツール_v1.0_配布用.zip`）の再作成は行っていない（Cycle 28の人手Excel確認完了後に実施予定、P4指示どおり）。

## 差分ファイル

- `docs/handoff/P2_Dex_to_CC/delivery_zip_distribution_preflight_instructions.md`（白リスト・禁止リスト・9a節の更新のみ）

Java・Mapper・schema・Excelテンプレート・compose.yaml・バックアップ／復元バッチ本体・`app.version`（`v1.0.5`のまま）には一切変更していない。

## commit

- commit hash: `8d1dd80`
