# CURRENT STATUS

## Cycle 28: 年度末Excelの金額整合性と印刷品質の抜本的改善（Take1〜3実装・検証完了、P4レビュー待ち）

- **状態**: CC(P3) がTake1→2→3の順にすべて実装・検証完了。`mvnw test`全件成功（新規ロールバックテスト含む）、Docker pilot実機で各Takeの受入確認を実施済み。
- **対象**: FitToHeight圧縮バグ修正・2-2/2-3残値クリア・年度全活動出力操作(Take1)、補助金内示額J7と様式2-3上部クリア(Take2)、新規テーブル`yearly_budget_income`による負担金・その他収入(Take3)。
- **app.version**: `v1.0.2` → `v1.0.3`
- **P3報告**: `docs/handoff/P3_CC_to_Dex/cycle_28_excel_amount_and_print_integrity.md`
- **CCからの申し送り事項（未実施・要確認）**: (1) 2-4テンプレートの不審な図形8個は「1個」というP2記述と一致せず推測削除せず保留、(2) 実際のExcel/LibreOfficeでの印刷プレビュー目視確認はサンドボックスに該当ソフトがなく未実施（プログラムでの構造検証のみ）。詳細はP3報告書「最終まとめ」参照。
- **次担当**: Dex (P4)。上記報告書のDIFFレビューとOK/NG判定、および申し送り事項2点の対応方針の判断。

## Current Cycle

- Cycle 28 (Excel Amount & Print) - Dex(P4) レビュー待ち

## 次の担当

- **Dex (P4)**: `docs/handoff/P3_CC_to_Dex/cycle_28_excel_amount_and_print_integrity.md` を読み、DIFFレビューとOK/NG判定を行う。

## 今回読むべきファイル

1. `AGENTS.md`
2. `docs/PROJECT_RULES.md`
3. `docs/handoff/WORKFLOW_RULES.md`
4. `docs/handoff/P3_CC_to_Dex/cycle_28_excel_amount_and_print_integrity.md`

## Stop Conditions

- `mapper/*.xml` 等のDBスキーマ変更は、影響範囲が大きいためDexの監査とKazumax様の承認が下りるまで絶対に行わない（Cycle28 Take3の`yearly_budget_income`新規テーブルはP2 5.1で明示許可済みのため実施済み）。
- 様式2-6等の印刷設定で `setFitHeight(1)` を設定することの絶対禁止（縦方向の圧縮事故防止）。
- `git reset --hard` / `git restore .` / `git clean` の自動実行禁止
- ホストMySQLの認証情報を聞かない・入力しない・接続しない
- Git履歴書換え・force pushは別途明示承認なしに実行しない

## 履歴アーカイブ
- 古い進捗や過去サイクルの読み物一覧は `docs/handoff/STATUS_ARCHIVE.md` および各 handoff フォルダを参照
