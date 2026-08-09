# CURRENT STATUS

## Cycle 29: Dockerデータのバックアップ／復元（実装・検証完了、P4レビュー待ち）

- **状態**: CC(P3)が実装・専用volume検証・CCクルー3観点セルフレビューを完了。
- **対象**: ホスト・DBパスワードを露出させないダンプ・復元バッチ、復元前の強制バックアップ、Git／ZIPからのSQL除外、専用volume検証。
- **app.version**: `v1.0.4` → `v1.0.5`
- **P3報告**: `docs/handoff/P3_CC_to_Dex/cycle_29_docker_backup_restore.md`
- **CCクルー結果**: 秘密情報露出=検出なし、復元ガード=問題なし、専用volume検証=合格（networksの`!override`漏れをCCクルーCが発見、修正・再検証済み）。
- **次担当**: Dex (P4)。パスワード非露出・復元ガード・専用volume検証をレビューする。

## Cycle 28: 年度末Excelの金額整合性と印刷品質の抜本的改善（並行確認中）

- **状態**: 実機での出力・印刷確認待ち。
- **次担当**: Kazumax様。実機で4項目の印刷・出力品質を確認する。

## Current Cycle

- Cycle 29 (Docker Backup & Restore) - Dex(P4) レビュー待ち
- Cycle 28 (Excel Amount & Print) - Kazumax様 実機確認中

## 次の担当

- **Dex(P4)**: `docs/handoff/P3_CC_to_Dex/cycle_29_docker_backup_restore.md` を読み、パスワード非露出・復元ガード・専用volume検証をレビューする。

## 今回読むべきファイル

1. `AGENTS.md`
2. `docs/PROJECT_RULES.md`
3. `docs/handoff/WORKFLOW_RULES.md`
4. `docs/handoff/P3_CC_to_Dex/cycle_29_docker_backup_restore.md`

## Stop Conditions

- 復元時に `backup_before_restore_...` の自動取得が失敗した場合、**絶対に**復元処理へ進んではならない。
- バックアップファイルの保存先 `backups/` をGitやZIPに含めてはならない。
- `docker compose` の `db` コンテナ以外に対してコマンドを発行してはならない（ホストDBへの接続禁止）。
- `git reset --hard` / `git restore .` / `git clean` の自動実行禁止
- ホストMySQLの認証情報を聞かない・入力しない・接続しない
- Git履歴書換え・force pushは別途明示承認なしに実行しない

## 履歴アーカイブ
- 古い進捗や過去サイクルの読み物一覧は `docs/handoff/STATUS_ARCHIVE.md` および各 handoff フォルダを参照
