# CURRENT STATUS

## Cycle 28: 年度末Excelの金額整合性と印刷品質の抜本的改善（並行準備中 - 高精度改訂版）

- **状態**: Air(P1) による設計（Blueprint改訂版）が完了し、事前監査へ回した。
- **対象**: 決算書類（様式2-2, 2-2-1, 2-3）の収入金額の正確な出力、過去残値・不要図形の排除、および全様式の適正な印刷設定（縦潰れ防止）と出力漏れ防止策。
- **備考**: CCがCycle 27を実装中に、Airが次なる危険タスクの設計を先行。データ粒度（新規収入テーブル）やPOI印刷の致命的バグ（FitToHeight圧縮）を回避する高精度な安全設計案とした。
- **P1設計書**: `docs/handoff/P1_Air_Blueprint/cycle_28_excel_amount_and_print_integrity.md`
- **次担当**: Dex (P2)。上記Blueprintを監査すること。

## Cycle 27: 活動日をすべての期日・受領日の正とする（実装・検証完了、P4レビュー待ち）

- **状態**: CC(P3) 実装・検証完了。`mvnw test`全件成功、Docker pilot実機で受入確認7点すべて確認済み。
- **対象**: `form.html`・`ProjectService.java`・`ExcelExportService.java`を対象とした期日の一本化。
- **app.version**: `v1.0.1` → `v1.0.2`
- **P3報告**: `docs/handoff/P3_CC_to_Dex/cycle_27_activity_date_single_source.md`（commit `0d45d37`）
- **次担当**: Dex (P4)。上記報告書のDIFFレビューとOK/NG判定。

## Current Cycle

- Cycle 27 (Activity Date) - Dex(P4) レビュー待ち
- Cycle 28 (Excel Amount & Print) - Dex(P2) 監査フェーズ（先行手配・改訂版、Cycle27とは別スレッド）

## 次の担当

- **Dex (P2)**: `docs/handoff/P1_Air_Blueprint/cycle_28_excel_amount_and_print_integrity.md` を読み、CC向けの安全な実装指示書（P2）を作成する。
- **Dex (P4)**: `docs/handoff/P3_CC_to_Dex/cycle_27_activity_date_single_source.md` を読み、DIFFレビューとOK/NG判定を行う。

## 今回読むべきファイル

1. `AGENTS.md`
2. `docs/PROJECT_RULES.md`
3. `docs/handoff/WORKFLOW_RULES.md`
4. `docs/handoff/P1_Air_Blueprint/cycle_28_excel_amount_and_print_integrity.md`（Dex P2向け）
5. `docs/handoff/P3_CC_to_Dex/cycle_27_activity_date_single_source.md`（Dex P4向け）

## Stop Conditions

- `mapper/*.xml` 等のDBスキーマ変更（負担金追加等）は、影響範囲が大きいためDexの監査とKazumax様の承認が下りるまで絶対に行わない。
- 様式2-6等の印刷設定で `setFitHeight(1)` を設定することの絶対禁止（縦方向の圧縮事故防止）。
- 画面上で既存の個別日付データが意図せず Null 等で上書きされることの禁止（Cycle 27）
- `git reset --hard` / `git restore .` / `git clean` の自動実行禁止
- ホストMySQLの認証情報を聞かない・入力しない・接続しない
- Git履歴書換え・force pushは別途明示承認なしに実行しない

## 履歴アーカイブ
- 古い進捗や過去サイクルの読み物一覧は `docs/handoff/STATUS_ARCHIVE.md` および各 handoff フォルダを参照
