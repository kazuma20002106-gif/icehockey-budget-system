# CURRENT STATUS

> **共通マニュアル整理（2026-08-14）完了**
> `manuals/AI_TEAM_WORKFLOW.md` は廃止し、有用な役割・通常/危険タスク分岐・Air非実装原則を `manuals/WORKFLOW_RULES.md` へ統合済み。`docs/handoff/WORKFLOW_RULES.md` はプロジェクト固有のルールなので削除しない。以後の詳細追加読みは `manuals/WORKFLOW_RULES.md` のみを使う。

> **2026-08-14 P4更新 — Cycle 36 Take3: OK**
> legacy 3経路のコピー名はExcel生成前に302 `error=non_official_name` で停止し、年度2経路の責任者未設定テストも網羅済み。画面版番号は `v1.00` へ更新し、初見利用者チェックリストDOCXを準備済み。現在はこのPCでの確認待ち。ZIP作成・同梱・展開試験は、確認合格後にのみ行う。

## Cycle 38: 新原本移行・ガソリン単価18円（CC(P3) Take2完了・Dex(P4)レビュー待ち）

- **状態**: Take1(commit `3872158`)がDex(P4)差し戻し（NG-1新規区分空欄POST拒否漏れ、NG-2交通費単価UI未統一、NG-3版番号未更新、NG-4CCクルー未実施）。Take2でNG-1〜4をすべて修正。CCクルーB（交通費単価観点）のレビューで、Take1に含まれていた既存バグ（編集画面を開くだけで保存済み交通費が現在の単価設定で再計算・上書きされる）を新規検出し、あわせて修正した。`app.version`を`v1.00`→`v1.01`へ更新。Kazumaxが確定した仕様（様式2-6「旅費」＝交通費のみ／「謝金」は入力欄なし・出力後Excel手入力／「使用料賃借料」＝借用料対応／旅行雑費・駐車料は新書式対象外で安全停止維持）を確認したが、**原本移行本体（Excel差し替え・全帳票のセル書込み移行）はTake2でも引き続き未着手**。mvn test全149件成功（Docker pilot、ホストDB非接続）。
- **P1設計書**: `docs/handoff/P1_Air_Blueprint/cycle_38_official_template_migration.md`
- **P2指示書**: `docs/handoff/P2_Dex_to_CC/cycle_38_official_template_migration.md`
- **P3報告(Take1)**: `docs/handoff/P3_CC_to_Dex/cycle_38_official_template_migration.md`
- **P4差し戻し(Take1)**: `docs/handoff/P4_Rollback/cycle_38_official_template_migration.md`
- **P3報告(Take2)**: `docs/handoff/P3_CC_to_Dex/cycle_38_official_template_migration_take2.md`
- **次担当**: Dex(P4)。Take2のNG-1〜4修正内容と、CCクルーBが検出した交通費再計算バグの修正をレビューすること。原本移行本体はDexの着手承認を待つ。

## Cycle 37: UIと年度末出力の安全停止（P4 OK・配布ZIP再作成済み・Kazumax実機確認待ち）

- **状態**: Dex(P2)承認の指示書に従い、F-1(2-4左詰め)・F-2(活動一覧ドロップダウン切れ解消)・F-3(年度末の不適合費目302安全停止)を実装。DB・版番号変更なし。実機で302リダイレクト等動作確認済み。Kazumax指示で配布ZIP再作成済み。
- **ZIP報告**: `docs/handoff/P3_CC_to_Dex/delivery_zip_v1_00_recreation.md`
- **次担当**: Kazumax。Docker初回起動試験・Explorer展開・チェックリストDOCXの実機確認を行い、配布可否を判断すること。

## マニュアル最適化・大統合タスク（Dex担当）

- **状態**: 複数ファイル（`WORKFLOW_RULES`, `AI_TEAM_WORKFLOW`など）に重複して散らばるチームルールを一本化し、トークン消費を削減するBlueprintをAir(P1)が作成。マニュアル整備はDexが管轄しているため、Dexにレビュー・統合実装までを一任する。
- **P1設計書**: `docs/handoff/P1_Air_Blueprint/manual_optimization_v2.md`
- **対象**: `docs/handoff/WORKFLOW_RULES.md`と`manuals/AI_TEAM_WORKFLOW.md`の削除、`manuals/WORKFLOW_RULES.md`への完全統合、`AGENTS.md`等の参照パス修正。
- **次担当**: Dex。Blueprintをレビューし、そのまま不要ファイルの削除と統合実装まで完了させること。

## Current Cycle

- Cycle 38 (Official Template Migration) - CC(P3) Take2完了、Dex(P4)レビュー待ち
- Cycle 37 (UI & Annual Validation) - P4 OK、配布ZIP再作成済み、Kazumax実機確認待ち
- マニュアル最適化タスク - Dex 作業待ち
- Cycle 36 (Release Safety Fixes) - CC(P3) Take3完了、Dex(P4)レビュー待ち

## 次の担当

- **Dex**: Cycle 38 Take2（`docs/handoff/P3_CC_to_Dex/cycle_38_official_template_migration_take2.md`）のP4レビュー。
- **Kazumax**: Cycle 37の配布ZIP実機確認。

## 今回読むべきファイル

1. `AGENTS.md`
2. `docs/PROJECT_RULES.md`
3. `docs/handoff/WORKFLOW_RULES.md`
4. 担当に応じた各種handoffファイル

## Stop Conditions

- `mapper/*.xml` 等のDBスキーマ変更や保存ロジック変更は行わない。
- 復元時に `backup_before_restore_...` の自動取得が失敗した場合、**絶対に**復元処理へ進んではならない。（別Cycle）
- `docker compose` の `db` コンテナ以外に対してコマンドを発行してはならない（ホストDBへの接続禁止）。
- `git reset --hard` / `git restore .` / `git clean` の自動実行禁止
- ホストMySQLの認証情報を聞かない・入力しない・接続しない
- Git履歴書換え・force pushは別途明示承認なしに実行しない

## 履歴アーカイブ
- 古い進捗や過去サイクルの読み物一覧は `docs/handoff/STATUS_ARCHIVE.md` および各 handoff フォルダを参照
