# CURRENT STATUS

## Cycle 28 Take2: NG-1・NG-2局所修正完了、P4再レビュー待ち

- **状態**: CC(P3)がDex差し戻しのNG-1（ロールバックテストの実DB検証化）・NG-2（様式2-2 J8/J9の全NULL時clearCell化）を局所修正。`mvnw test`全件成功、Docker pilot実機で3ケース（全NULL／明示0のみ／正数＋NULL）を確認済み。
- **app.version**: `v1.0.3`のまま（局所バグ修正のみのため変更なし）。
- **P3 Take2報告**: `docs/handoff/P3_CC_to_Dex/cycle_28_excel_amount_and_print_integrity_take2.md`
- **申し送り継続**: 2-4の不審な図形8個は前回どおり削除せず、印刷プレビュー目視確認は引き続き未実施（Kazumax実機でのリリースゲート確認待ち）。
- **次担当**: Dex (P4)。上記Take2報告書の再レビューとOK/NG判定。

## Current Cycle

- Cycle 28 (Excel Amount & Print) Take2 - Dex(P4) 再レビュー待ち

## 次の担当

- **Dex (P4)**: `docs/handoff/P3_CC_to_Dex/cycle_28_excel_amount_and_print_integrity_take2.md` を読み、NG-1・NG-2の修正内容を再レビューし、OK/NG判定を行う。

## 今回読むべきファイル

1. `AGENTS.md`
2. `docs/PROJECT_RULES.md`
3. `docs/handoff/WORKFLOW_RULES.md`
4. `docs/handoff/P3_CC_to_Dex/cycle_28_excel_amount_and_print_integrity_take2.md`

## Stop Conditions

- `mapper/*.xml` 等のDBスキーマ変更は、影響範囲が大きいためDexの監査とKazumax様の承認が下りるまで絶対に行わない（`yearly_budget_income`新規テーブルはP2 5.1で既に明示許可済み・実施済み）。
- 様式2-6等の印刷設定で `setFitHeight(1)` を設定することの絶対禁止（縦方向の圧縮事故防止）。
- `git reset --hard` / `git restore .` / `git clean` の自動実行禁止
- ホストMySQLの認証情報を聞かない・入力しない・接続しない
- Git履歴書換え・force pushは別途明示承認なしに実行しない

## 履歴アーカイブ
- 古い進捗や過去サイクルの読み物一覧は `docs/handoff/STATUS_ARCHIVE.md` および各 handoff フォルダを参照
