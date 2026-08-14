# CURRENT STATUS

> **共通マニュアル整理（2026-08-14）完了**
> `manuals/AI_TEAM_WORKFLOW.md` は廃止し、有用な役割・通常/危険タスク分岐・Air非実装原則を `manuals/WORKFLOW_RULES.md` へ統合済み。`docs/handoff/WORKFLOW_RULES.md` はプロジェクト固有のルールなので削除しない。以後の詳細追加読みは `manuals/WORKFLOW_RULES.md` のみを使う。

> **2026-08-14 P4更新 — Cycle 36 Take3: OK**
> legacy 3経路のコピー名はExcel生成前に302 `error=non_official_name` で停止し、年度2経路の責任者未設定テストも網羅済み。画面版番号は `v1.00` へ更新し、初見利用者チェックリストDOCXを準備済み。現在はこのPCでの確認待ち。ZIP作成・同梱・展開試験は、確認合格後にのみ行う。

## Cycle 37: UIと年度末出力の安全停止（P4 OK・配布ZIP再作成済み・Kazumax実機確認待ち）

- **状態**: Dex(P2)承認の指示書に従い、F-1(様式2-4「日程及び内容」「事業の成果」左右4セルを左詰め、専用CellStyleで他セル非干渉)・F-2(活動一覧`.sticky-table-wrap`のmax-height/overflow-y除去でドロップダウン切れ解消)・F-3(年度末様式2-2-1に存在しない費目を`AnnualFormCompatibilityException`でExcel生成前に検出し、`/export/year/preview`・`/export/year/download`・legacy `/activity/export/annual`のすべてで302 `error=annual_form_incompatible`へ安全停止。活動名・費目名・金額はURLに載せない)を実装。`書類.xlsx`・DB schema・Mapper/金額計算/Docker/版番号には触れていない。実装中、pilot DBの実データ(id=3, トップチーム活用, 駐車料金入力あり)がF-3の対象そのものであることが判明し、既存の実DB回帰テスト2件を追加フィルタで対応。mvn test全134件成功(Docker pilot)。Docker pilot実出力でF-1(XML書式比較)・F-2(360px/1280pxのドロップダウン表示)・F-3(実データでの302確認)をすべて確認済み。`app.version`はこのCycleでは変更していない。
- **P1設計書**: `docs/handoff/P1_Air_Blueprint/cycle_37_ui_and_annual_validation.md`
- **P2指示書**: `docs/handoff/P2_Dex_to_CC/cycle_37_ui_and_annual_validation.md`
- **P3報告**: `docs/handoff/P3_CC_to_Dex/cycle_37_ui_and_annual_validation.md`
- **P4レビュー**: `docs/handoff/P4_Dex_Review/cycle_37_ui_and_annual_validation.md`
- **P4判定**: OK。F-1はCellStyleを対象4セルだけに複製して横位置のみ変更しており、共有スタイルに干渉しない。F-3は既存ガード順序を維持し、実機でも不適合データがHTTP 302で設定画面へ戻り、URLに活動名・費目名・金額が出ないことを確認。
- **配布ZIP再作成**: Kazumax明示指示によりCC(P3)が`アイスホッケー書類ツール_v1.00_配布用.zip`（87ファイル、約2.62MB）を白リスト方式で再作成済み。最上位に`はじめに_初期確認チェックリスト_v1.00.docx`と`データ移行・バックアップ復元_かんたん手順_v1.00.docx`の2本のDOCXを同梱（Kazumax追加指示で後者を追加）。必須ファイル21項目・禁止物0件・`app.version=v1.00`・展開後の両DOCX（OOXML構造として正常、`v1.00`表記あり）を確認。Docker起動試験・Explorer展開実機確認は未実施（Kazumax確認レベル: 必須確認/軽い確認、詳細は報告書参照）。DB・既存データは変更していない。
- **ZIP報告**: `docs/handoff/P3_CC_to_Dex/delivery_zip_v1_00_recreation.md`
- **次担当**: Kazumax。Docker初回起動試験・Explorer展開・チェックリストDOCXの実機確認を行い、配布可否を判断すること。

## マニュアル最適化・大統合タスク（Dex担当）

- **状態**: 複数ファイル（`WORKFLOW_RULES`, `AI_TEAM_WORKFLOW`など）に重複して散らばるチームルールを一本化し、トークン消費を削減するBlueprintをAir(P1)が作成。マニュアル整備はDexが管轄しているため、Dexにレビュー・統合実装までを一任する。
- **P1設計書**: `docs/handoff/P1_Air_Blueprint/manual_optimization_v2.md`
- **対象**: `docs/handoff/WORKFLOW_RULES.md`と`manuals/AI_TEAM_WORKFLOW.md`の削除、`manuals/WORKFLOW_RULES.md`への完全統合、`AGENTS.md`等の参照パス修正。
- **次担当**: Dex。Blueprintをレビューし、そのまま不要ファイルの削除と統合実装まで完了させること。

## Cycle 36: 提出漏れ・金額漏れを防ぐリリース安全修正（CC(P3) Take3完了・Dex(P4)レビュー待ち）

- **状態**: P4差し戻し(Take2)のNG-3/NG-4をTake3として最小修正。NG-3: legacy 3経路（`/activity/{id}/export`(2-5/2-6以外)、`/activity/export/year`、`/activity/export/annual`）で、Excel生成前に`preflightOfficialProjectNames`を呼びコピー名(id=195)検知時は`/activity?...&error=non_official_name`へ302 redirectするよう修正（従来HTTP 500だった）。NG-4: legacy年度2経路の氏名空白・電話空白テスト、3経路のコピー名検知テスト、2-5/2-6除外テストを追加。id=195・Mapper/SQL/Excelテンプレート/金額計算/Docker/ZIP/版番号には触れていない。mvn test全114件成功(Docker pilot)。Docker pilot実出力でNG-3の改善（500→302）を確認済み。`app.version=v1.0.18`のまま。
- **P1設計書**: `docs/handoff/P1_Air_Blueprint/cycle_36_release_safety_fixes.md`
- **P2指示書**: `docs/handoff/P2_Dex_to_CC/cycle_36_release_safety_fixes.md`
- **P3報告(Take1)**: `docs/handoff/P3_CC_to_Dex/cycle_36_release_safety_fixes.md`
- **P4差し戻し(Take1)**: `docs/handoff/P4_Rollback/cycle_36_release_safety_fixes.md`
- **P3報告(Take2)**: `docs/handoff/P3_CC_to_Dex/cycle_36_release_safety_fixes_take2.md`
- **P4差し戻し(Take2)**: `docs/handoff/P4_Rollback/cycle_36_release_safety_fixes_take2.md`
- **P3報告(Take3)**: `docs/handoff/P3_CC_to_Dex/cycle_36_release_safety_fixes_take3.md`
- **次担当**: Dex(P4)。Take3のNG-3/NG-4対応をレビューすること。
- **P4 OK後の確定工程**: 画面版を`v1.00`へ変更後、初見利用者向けチェックリスト（DOCX/PDF）を最新版へ更新し、配布ZIP最上位へ同梱する。ZIP展開後にチェックリストを開けることも受入確認に含める。詳細は`docs/proposals/release_checklist_first_time_user_redesign.md`。

## 緊急差し戻し: 様式2-4 原本値残存3件（P4 OK）

- **状態**: 参加人員「計」（左R19/右AI19）を必ず数値出力、`clearSide24()`の左右非対称バグ（右面クリア時に左面R19/T19を誤って消す）を修正、任意3項目（宿舎名/日程及び内容/事業の成果）NULL時の空欄化、summary欠損時の施設等経費5項目の初期値0化を実装。`writeSafeNumeric`への数式除去処理追加（89箇所へ影響）もDex(P4)がOK判定済み。commit `c8011e5f929c8156eeffe2ddb366cc34adfd6a89`（app.version v1.0.18）。
- **P4報告**: `docs/handoff/P4_Dex_Review/urgent_form24_participant_total_stale_template.md`
- **ZIP/提出**: Cycle 36完了・P4 OKまで引き続き禁止。

## Cycle 35: 印刷設定の原本復元（P4 OK・Kazumax印刷確認済み）

- **状態**: 6シート全件のpageSetUpPr/pageSetupがバイト単位で原本と完全一致することを確認。mvn test全61件成功。`app.version=v1.0.17`。ZIP作成・提出は禁止を継続。

## Cycle 34: 最終チェック指摘の一括修正（Take3 P4 OK・Kazumax最終確認保留中）

- **状態**: Take3対応完了。`app.version=v1.0.16`。Kazumaxの最終Excel目視確認は保留中。

## リリースゲート: 総合厳格監査 Take3（Hotfix Take2・P4 OK）

- **状態**: 2-2-1×3の横幅1ページ固定、2-4=84 / 2-5=属性なし(100) / 2-6=89、金額・DB・原本非干渉を確認。`app.version=v1.0.12`。

## Current Cycle

- Cycle 37 (UI & Annual Validation) - P4 OK、配布ZIP再作成済み、Kazumax実機確認待ち
- マニュアル最適化タスク - Dex 作業待ち
- Cycle 36 (Release Safety Fixes) - CC(P3) Take3完了、Dex(P4)レビュー待ち
- 緊急差し戻し (Form 2-4 Stale Template Fix) - P4 OK
- Cycle 35 (Print Setup Restore) - P4 OK、Kazumax印刷プレビュー確認待ち
- Cycle 34 (Final Check Fixes) - Take3 P4 OK、Kazumax実機確認保留中
- Release Gate Take3 (Hotfix Take2) - Kazumax実機最終確認待ち

## 次の担当

- **Kazumax**: `docs/handoff/P3_CC_to_Dex/delivery_zip_v1_00_recreation.md` を読み、配布ZIPのDocker初回起動試験・Explorer展開・チェックリストDOCXの実機確認を行う。
- **Dex**: マニュアル整理、Cycle 36 Take3のP4レビュー。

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
