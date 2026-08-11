# CURRENT STATUS

## Cycle 31: 予算管理の入力性・初見導線の改善（CC実装完了・Dex(P4)レビュー待ち）

- **状態**: 金額7欄のスピナー非表示・空状態への「活動を登録する」導線・ガイド②③の順序矛盾解消を実装。1280/360px幅とDocker pilotでDOM実測により確認済み、compile済み、`app.version=v1.0.7`。
- **P3報告**: `docs/handoff/P3_CC_to_Dex/cycle_31_budget_ui_fixes.md`
- **次担当**: Dex(P4)。DIFFレビューし、OK/NGを判定する。

## Cycle 28: 年度末Excelの金額整合性と印刷品質の抜本的改善（並行確認中）

- **状態**: 実機での出力・印刷確認待ち。
- **次担当**: Kazumax様。実機で4項目の印刷・出力品質を確認する。

## Current Cycle

- Cycle 31 (Budget UI & First-use guidance) - Dex(P4) レビュー待ち
- Cycle 30 (Header Layout) - P4 OK、Kazumax軽い表示確認待ち
- Cycle 29 (Docker Backup & Restore) - P4最終OK。最終ZIP再作成はCycle 28確認後
- Cycle 28 (Excel Amount & Print) - Kazumax様 実機確認中

## 次の担当

- **Dex(P4)**: `docs/handoff/P3_CC_to_Dex/cycle_31_budget_ui_fixes.md` を読み、DIFFレビュー・OK/NG判定を行う。

## 今回読むべきファイル

1. `AGENTS.md`
2. `docs/PROJECT_RULES.md`
3. `docs/handoff/WORKFLOW_RULES.md`
4. `docs/handoff/P3_CC_to_Dex/cycle_31_budget_ui_fixes.md`

## Stop Conditions

- `mapper/*.xml` 等のDBスキーマ変更や保存ロジック変更は行わない。
- 復元時に `backup_before_restore_...` の自動取得が失敗した場合、**絶対に**復元処理へ進んではならない。（別Cycle）
- `docker compose` の `db` コンテナ以外に対してコマンドを発行してはならない（ホストDBへの接続禁止）。
- `git reset --hard` / `git restore .` / `git clean` の自動実行禁止
- ホストMySQLの認証情報を聞かない・入力しない・接続しない
- Git履歴書換え・force pushは別途明示承認なしに実行しない

## 履歴アーカイブ
- 古い進捗や過去サイクルの読み物一覧は `docs/handoff/STATUS_ARCHIVE.md` および各 handoff フォルダを参照
