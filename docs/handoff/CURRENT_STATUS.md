# CURRENT STATUS

## Cycle 29 Take2: 配布ZIP同梱設計の是正完了、P4最終レビュー待ち

- **状態**: CC(P3)が配布ZIP白リストへバックアップ/復元関連6ファイルを追加し、空ステージングで構成確認済み。
- **対象**: 配布ZIP白リスト・禁止リストの同梱設計のみ（DB・Docker volume・Java・Excel・バックアップ/復元本体は無変更）。
- **app.version**: `v1.0.5`のまま（設計変更のみのため変更なし）。
- **P3 Take2報告**: `docs/handoff/P3_CC_to_Dex/cycle_29_docker_backup_restore_take2.md`
- **次担当**: Dex (P4)。配布ZIP同梱設計の是正内容を最終レビューする。

## Cycle 28: 年度末Excelの金額整合性と印刷品質の抜本的改善（並行確認中）

- **状態**: 実機での出力・印刷確認待ち。
- **次担当**: Kazumax様。実機で4項目の印刷・出力品質を確認する。

## Current Cycle

- Cycle 29 (Docker Backup & Restore) Take2 - Dex(P4) 最終レビュー待ち
- Cycle 28 (Excel Amount & Print) - Kazumax様 実機確認中

## 次の担当

- **Dex(P4)**: `docs/handoff/P3_CC_to_Dex/cycle_29_docker_backup_restore_take2.md` を読み、配布ZIP同梱設計の是正内容を最終レビューする。

## 今回読むべきファイル

1. `AGENTS.md`
2. `docs/PROJECT_RULES.md`
3. `docs/handoff/WORKFLOW_RULES.md`
4. `docs/handoff/P3_CC_to_Dex/cycle_29_docker_backup_restore_take2.md`

## Stop Conditions

- 復元時に `backup_before_restore_...` の自動取得が失敗した場合、**絶対に**復元処理へ進んではならない。
- バックアップファイルの保存先 `backups/` をGitやZIPに含めてはならない。
- `docker compose` の `db` コンテナ以外に対してコマンドを発行してはならない（ホストDBへの接続禁止）。
- `git reset --hard` / `git restore .` / `git clean` の自動実行禁止
- ホストMySQLの認証情報を聞かない・入力しない・接続しない
- Git履歴書換え・force pushは別途明示承認なしに実行しない

## 履歴アーカイブ
- 古い進捗や過去サイクルの読み物一覧は `docs/handoff/STATUS_ARCHIVE.md` および各 handoff フォルダを参照
