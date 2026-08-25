# CURRENT STATUS

> **共通マニュアル整理（2026-08-14）完了**
> `manuals/AI_TEAM_WORKFLOW.md` は廃止し、有用な役割・通常/危険タスク分岐・Air非実装原則を `manuals/WORKFLOW_RULES.md` へ統合済み。`docs/handoff/WORKFLOW_RULES.md` はプロジェクト固有のルールなので削除しない。以後の詳細追加読みは `manuals/WORKFLOW_RULES.md` のみを使う。

> **2026-08-14 P4更新 — Cycle 36 Take3: OK**
> legacy 3経路のコピー名はExcel生成前に302 `error=non_official_name` で停止し、年度2経路の責任者未設定テストも網羅済み。画面版番号は `v1.00` へ更新し、初見利用者チェックリストDOCXを準備済み。現在はこのPCでの確認待ち。ZIP作成・同梱・展開試験は、確認合格後にのみ行う。

## Cycle 38: 新原本移行・ガソリン単価18円（Stage2実装完了・Dex(P4)レビュー待ち）

- **状態**: Stage1（ガソリン単価18円永続化・新規活動の予算区分制限）はTake2(commit `e28f2e5`)でDex(P4) OK。Stage2（新Excel原本12シートへの全面移行）をCC(P3)が実装。`src/main/resources/書類.xlsx`を新原本へ差し替え、費目remap（旅行雑費・駐車料の欄廃止に伴う安全停止を区分1へ拡張含む）、様式2-6を旅費(交通費のみ)/謝金(空欄)へ再設計、様式2-7を年度末出力へ空欄クローン追加。CCクルーBのレビューで`ActivityController.exportYear`の安全停止漏れを検出・修正。**未解決事項1件**: 新原本の様式2-4に選択丸（活動名/種別を示す図形）が存在しない（詳細はP3報告1.5節）。`app.version=v1.02`。mvn test全148件成功。
- **P1設計書(Stage1)**: `docs/handoff/P1_Air_Blueprint/cycle_38_official_template_migration.md`
- **P1設計書(Stage2)**: `docs/handoff/P1_Air_Blueprint/cycle_38_official_template_migration_stage2.md`
- **P2指示書(Stage1)**: `docs/handoff/P2_Dex_to_CC/cycle_38_official_template_migration.md`
- **P2指示書(Stage2)**: `docs/handoff/P2_Dex_to_CC/cycle_38_official_template_migration_stage2.md`
- **P3報告(Take2/Stage1)**: `docs/handoff/P3_CC_to_Dex/cycle_38_official_template_migration_take2.md`
- **P4レビュー(Take2/Stage1 OK)**: `docs/handoff/P4_Dex_Review/cycle_38_official_template_migration_take2.md`
- **P3報告(Stage2)**: `docs/handoff/P3_CC_to_Dex/cycle_38_official_template_migration_stage2.md`
- **次担当**: Dex(P4)。Stage2実装のレビューと、様式2-4選択丸の未解決事項（Kazumax確認が必要）の扱いを判断すること。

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

- Cycle 38 (Official Template Migration) - Stage1 P4 OK、Stage2実装完了、Dex(P4)レビュー待ち
- Cycle 37 (UI & Annual Validation) - P4 OK、配布ZIP再作成済み、Kazumax実機確認待ち
- マニュアル最適化タスク - Dex 作業待ち
- Cycle 36 (Release Safety Fixes) - CC(P3) Take3完了、Dex(P4)レビュー待ち

## 次の担当

- **Dex**: Cycle 38 Stage2（`docs/handoff/P3_CC_to_Dex/cycle_38_official_template_migration_stage2.md`）のP4レビュー。
- **Kazumax**: Cycle 37の配布ZIP実機確認、および様式2-4選択丸の扱い（原本追加依頼／□文字活用／手書き運用のいずれか）の確認。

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
