# CURRENT STATUS

## Cycle 28 Take3: バージョン規則差し戻し対応完了、P4最終レビュー待ち

- **状態**: CC(P3)がNG-3（バージョン未更新）を修正。`app.version`をv1.0.4へ更新し、`[v1.0.4]`commitを作成済み。
- **app.version**: `v1.0.3` → `v1.0.4`
- **P3 Take3報告**: `docs/handoff/P3_CC_to_Dex/cycle_28_excel_amount_and_print_integrity_take3.md`
- **申し送り継続**: 2-4の不審な図形8個は削除せず、印刷プレビュー目視確認はKazumax実機での必須確認待ち。
- **次担当**: Dex (P4)。最終DIFFレビューとKazumax向け印刷確認項目の提示。

## Current Cycle

- Cycle 28 (Excel Amount & Print) Take3 - Dex(P4) 最終レビュー待ち

## 次の担当

- **Dex (P4)**: `docs/handoff/P3_CC_to_Dex/cycle_28_excel_amount_and_print_integrity_take3.md` を読み、最終DIFFレビューとOK/NG判定、Kazumax向け印刷確認項目を出す。

## 今回読むべきファイル

1. `AGENTS.md`
2. `docs/PROJECT_RULES.md`
3. `docs/handoff/WORKFLOW_RULES.md`
4. `docs/handoff/P3_CC_to_Dex/cycle_28_excel_amount_and_print_integrity_take3.md`

## Stop Conditions

- `mapper/*.xml` 等のDBスキーマ変更は、影響範囲が大きいためDexの監査とKazumax様の承認が下りるまで絶対に行わない（`yearly_budget_income`新規テーブルはP2 5.1で既に明示許可済み・実施済み）。
- 様式2-6等の印刷設定で `setFitHeight(1)` を設定することの絶対禁止（縦方向の圧縮事故防止）。
- `git reset --hard` / `git restore .` / `git clean` の自動実行禁止
- ホストMySQLの認証情報を聞かない・入力しない・接続しない
- Git履歴書換え・force pushは別途明示承認なしに実行しない

## 履歴アーカイブ
- 古い進捗や過去サイクルの読み物一覧は `docs/handoff/STATUS_ARCHIVE.md` および各 handoff フォルダを参照
