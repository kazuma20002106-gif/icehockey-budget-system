# CURRENT STATUS

## Cycle 30: 上部ヘッダーの本文重なり修正（CC実装完了・Dex(P4)レビュー待ち）

- **状態**: `layout.html`の`fixed-top`→`sticky-top`、CSSの固定60px上余白削除を実施。800/1280/360px幅、`/dashboard`・`/activity`・`/export`でDOM実測（`getBoundingClientRect`）により重なりなしを確認。compile済み、`app.version=v1.0.6`。
- **注記**: 作業対象外の`.cursorrules`・`AGENTS.md`・`CLAUDE.md`・`docs/PROJECT_RULES.md`・`docs/handoff/WORKFLOW_RULES.md`・`manuals/AI_TEAM_WORKFLOW.md`・`manuals/WORKFLOW_RULES.md`にCC未編集の差分あり（マニュアル同期由来と推測）。CCはcommit対象に含めていない。
- **P3報告**: `docs/handoff/P3_CC_to_Dex/cycle_30_header_layout_overlap_fix.md`
- **次担当**: Dex(P4)。DIFFレビューし、OK/NGを判定する。

## Cycle 28: 年度末Excelの金額整合性と印刷品質の抜本的改善（並行確認中）

- **状態**: 実機での出力・印刷確認待ち。
- **次担当**: Kazumax様。実機で4項目の印刷・出力品質を確認する。

## Current Cycle

- Cycle 30 (Header Layout) - Dex(P4) レビュー待ち
- Cycle 29 (Docker Backup & Restore) - P4最終OK。最終ZIP再作成はCycle 28確認後
- Cycle 28 (Excel Amount & Print) - Kazumax様 実機確認中

## 次の担当

- **Dex(P4)**: `docs/handoff/P3_CC_to_Dex/cycle_30_header_layout_overlap_fix.md` を読み、DIFFレビュー・OK/NG判定を行う。

## 今回読むべきファイル

1. `AGENTS.md`
2. `docs/PROJECT_RULES.md`
3. `docs/handoff/WORKFLOW_RULES.md`
4. `docs/handoff/P3_CC_to_Dex/cycle_30_header_layout_overlap_fix.md`

## Stop Conditions

- 復元時に `backup_before_restore_...` の自動取得が失敗した場合、**絶対に**復元処理へ進んではならない。
- バックアップファイルの保存先 `backups/` をGitやZIPに含めてはならない。
- `docker compose` の `db` コンテナ以外に対してコマンドを発行してはならない（ホストDBへの接続禁止）。
- `git reset --hard` / `git restore .` / `git clean` の自動実行禁止
- ホストMySQLの認証情報を聞かない・入力しない・接続しない
- Git履歴書換え・force pushは別途明示承認なしに実行しない

## 履歴アーカイブ
- 古い進捗や過去サイクルの読み物一覧は `docs/handoff/STATUS_ARCHIVE.md` および各 handoff フォルダを参照
