# CURRENT STATUS

## Cycle 32: 提出帳票の印刷完全性・人数上限ガード（Take2完了・Dex(P4)再レビュー待ち）

- **状態**: P4差し戻し(NG-1: 図形8個限定削除の厳密テスト不足／NG-2: 上限超過時0バイト出力テスト不足)に対応。本体実装コードは無変更、テスト強化のみで解消（原因は原本テンプレートに一部区分の選択丸が元々存在しないという既存制約であり、Cycle32の新規バグではないと判明）。mvn test全件成功、CCクルー3観点セルフレビューいずれも「採用」。`app.version=v1.0.9`。
- **P3報告(Take2)**: `docs/handoff/P3_CC_to_Dex/cycle_32_excel_print_capacity_take2.md`
- **次担当**: Dex(P4)。Take2の再レビューを行う。

## Cycle 31: 予算管理の入力性・初見導線の改善（P4 OK）

- **状態**: P4 OK。予算管理の金額7欄だけスピナー非表示、活動未登録時の登録導線、実際の予算入力順に合わせたガイドを確認済み。`app.version=v1.0.7`。
- **P4レビュー**: `docs/handoff/P4_Dex_Review/cycle_31_budget_ui_fixes.md`
- **Kazumax確認**: 軽い確認。予算管理の金額欄へマウスを重ね、1円ずつの矢印が出ず直接入力できることを確認（保存不要）。

## Cycle 28: 年度末Excelの金額整合性と印刷品質の抜本的改善（並行確認中）

- **状態**: 実機での出力・印刷確認待ち。
- **次担当**: Kazumax様。実機で4項目の印刷・出力品質を確認する。

## Current Cycle

- Cycle 32 (Excel Print & Capacity) - Dex(P4) レビュー待ち
- Cycle 31 (Budget UI & First-use guidance) - Kazumax軽い表示確認待ち
- Cycle 30 (Header Layout) - P4 OK、Kazumax軽い表示確認待ち
- Cycle 29 (Docker Backup & Restore) - P4最終OK。最終ZIP再作成はCycle 28確認後
- Cycle 28 (Excel Amount & Print) - Kazumax様 実機確認中

## 次の担当

- **Dex(P4)**: `docs/handoff/P3_CC_to_Dex/cycle_32_excel_print_capacity_take2.md` を読み、Take2の再レビューを行う。

## 今回読むべきファイル

1. `AGENTS.md`
2. `docs/PROJECT_RULES.md`
3. `docs/handoff/WORKFLOW_RULES.md`
4. `docs/handoff/P3_CC_to_Dex/cycle_32_excel_print_capacity_take2.md`

## Stop Conditions

- `mapper/*.xml` 等のDBスキーマ変更や保存ロジック変更は行わない。
- 復元時に `backup_before_restore_...` の自動取得が失敗した場合、**絶対に**復元処理へ進んではならない。（別Cycle）
- `docker compose` の `db` コンテナ以外に対してコマンドを発行してはならない（ホストDBへの接続禁止）。
- `git reset --hard` / `git restore .` / `git clean` の自動実行禁止
- ホストMySQLの認証情報を聞かない・入力しない・接続しない
- Git履歴書換え・force pushは別途明示承認なしに実行しない

## 履歴アーカイブ
- 古い進捗や過去サイクルの読み物一覧は `docs/handoff/STATUS_ARCHIVE.md` および各 handoff フォルダを参照
