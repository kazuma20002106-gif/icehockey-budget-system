# CURRENT STATUS

> **共通マニュアル大掃除（2026-08-31）完了**
> `manuals/WORKFLOW_RULES.md` と `docs/handoff/WORKFLOW_RULES.md` を廃止。必要な共通要点は軽量化した `AGENTS.md` / `manuals/STARTUP_CHECKLIST.md` へ、当プロジェクトの引き継ぎ・復旧・Git安全ルールは `docs/PROJECT_RULES.md` へ統合した。共通テンプレートと同期スクリプトを更新し、3プロジェクトへの同期も確認済み。実行記録: `docs/handoff/manual_consolidation_execution_20260831.md`。

> **2026-08-14 P4更新 — Cycle 36 Take3: OK**
> legacy 3経路のコピー名はExcel生成前に302 `error=non_official_name` で停止し、年度2経路の責任者未設定テストも網羅済み。画面版番号は `v1.00` へ更新し、初見利用者チェックリストDOCXを準備済み。現在はこのPCでの確認待ち。ZIP作成・同梱・展開試験は、確認合格後にのみ行う。

> **Kazumax相談用の全体像**: `docs/handoff/KAZUMAX_PROJECT_ROADMAP.md` に、いま・次・その次の進め方とAir/Dex/CCの役割をまとめた。技術的な正本は各Cycleのhandoffを優先する。

## Cycle 39: ふるさと新原本対応（P4 OK・軽いExcel確認待ち）

- **状態**: P4 NG指摘2件を是正。(1) アプリ内ふるさと2-4テンプレートの`xl/drawings/drawing2.xml`から、公式原本にない印刷範囲外楕円4個(col=38, id=2-5)をXML要素単位で除去し、実測どおり選択丸6個のみに一致することを確認。選手強化費2-4・外部公式原本には触れていない。(2) `ExcelExportServiceCycle39Test`へ`@Transactional`を付与し、区分3・`訪問`の新規保存（`ProjectService.saveProject()`実呼び出し）→ふるさと2-4出力までを実データE2Eで検証（成年男子/少年女子の男女振り分け、超過費目の安全停止を含む）。テスト終了時に自動ロールバックされ、Docker pilot DBへコミットされないことをテスト後に直接確認済み。mvn test全件成功。`app.version=v1.05`。
- **P1設計書**: `docs/handoff/P1_Air_Blueprint/cycle_39_furusato_template_alignment.md`
- **P2指示書**: `docs/handoff/P2_Dex_to_CC/cycle_39_furusato_template_alignment.md`
- **P3報告(Take1)**: `docs/handoff/P3_CC_to_Dex/cycle_39_furusato_template_alignment.md`
- **P4差し戻し**: `docs/handoff/P4_Rollback/cycle_39_furusato_template_alignment.md`
- **P3報告(Take2)**: `docs/handoff/P3_CC_to_Dex/cycle_39_furusato_template_alignment_take2.md`
- **P4レビュー(Take2)**: `docs/handoff/P4_Dex_Review/cycle_39_furusato_template_alignment_take2.md`
- **次担当**: Kazumax。Cycle38とまとめてExcelの軽い目視確認後、最終統合判断。

## Cycle 38: 新原本移行・ガソリン単価18円（Stage2 Take2・P4 OK）

- **状態**: Stage1はTake2(commit `e28f2e5`)でDex(P4) OK。Stage2（新Excel原本12シートへの全面移行）を実装。選手強化費2-4の選択丸12個を、Kazumaxが追加保存した最新公式原本から実測・機械移植して復元した（Take2）。座標は新規計算せず移植元のまま。mvn test全148件成功。`app.version=v1.03`。**区分2/3の新規入力・出力有効化、配布ZIP作成は、区分別2-4対応をP4 OKとするまで引き続き禁止。** 追加監査（トップチーム／ふるさとの2-4誤出力、ふるさと`訪問`未対応）の詳細は `docs/handoff/P4_Dex_Review/cycle_38_template_delta_audit_20260831.md`、対応はCycle 39で実施。
- **P3報告(Stage2)**: `docs/handoff/P3_CC_to_Dex/cycle_38_official_template_migration_stage2.md`
- **P4差し戻し(Stage2 Take2)**: `docs/handoff/P4_Rollback/cycle_38_official_template_migration_stage2.md`
- **P3報告(Stage2 Take2)**: `docs/handoff/P3_CC_to_Dex/cycle_38_official_template_migration_stage2_take2.md`
- **P4レビュー(Stage2 Take2)**: `docs/handoff/P4_Dex_Review/cycle_38_official_template_migration_stage2_take2.md`
- **次担当**: Kazumax。Cycle39とまとめて選択丸の軽いExcel目視確認。

## Cycle 37: UIと年度末出力の安全停止（P4 OK・配布ZIP再作成済み・Kazumax実機確認待ち）

- **状態**: Dex(P2)承認の指示書に従い実装、実機動作確認済み。Kazumax指示で配布ZIP再作成済み。
- **ZIP報告**: `docs/handoff/P3_CC_to_Dex/delivery_zip_v1_00_recreation.md`
- **次担当**: Kazumax。Docker初回起動試験・Explorer展開・チェックリストDOCXの実機確認。

## Cycle 40後 厳重監査: Cycle 41で是正済み（P4 OK・軽いExcel確認待ち）

- **状態**: CCの修正なし読み取り専用監査で発見した2件を、Dex(P4)が公式原本とアプリ内テンプレートで独立再照合し確定した。(NG-1) 選手強化費2-4のD11/U11は原本の2改行文字列を失い、原本にない`□`を含む。(NG-2) `drawing1.xml`に原本にないcol38,row6/8の楕円4個が残り、既存削除処理の対象外。金額・DB・保存・選択丸12個の選択ロジックは監査上OK。テンプレート限定の是正をAir(P1)で設計し、完全プロセスへ戻す。
- **P1設計書**: `docs/handoff/P1_Air_Blueprint/cycle_40_ui_physical_lock.md`
- **P2指示書**: `docs/handoff/P2_Dex_to_CC/cycle_40_ui_physical_lock.md`
- **P3報告(Take1)**: `docs/handoff/P3_CC_to_Dex/cycle_40_ui_physical_lock.md`
- **P4差し戻し**: `docs/handoff/P4_Rollback/cycle_40_ui_physical_lock.md`
- **P3報告(Take2)**: `docs/handoff/P3_CC_to_Dex/cycle_40_ui_physical_lock_take2.md`
- **P4レビュー(Take2)**: `docs/handoff/P4_Dex_Review/cycle_40_ui_physical_lock_take2.md`
- **CC厳重監査指示**: `docs/handoff/P2_Dex_to_CC/cycle_40_post_p4_strict_original_audit.md`
- **P3厳重監査報告**: `docs/handoff/P3_CC_to_Dex/cycle_40_post_p4_strict_original_audit.md`
- **P4差し戻し**: `docs/handoff/P4_Rollback/cycle_40_post_p4_strict_original_audit.md`
- **次担当**: Kazumax。Cycle 41の軽いExcel目視確認を行う。

## v1.1 更新方式（Dex(P2)結論・Kazumax判断待ち）

- **状態**: Airの更新相談を技術監査し、通常ZIPを旧フォルダーへ手作業で上書きする案は不採用とした。新ZIPを別フォルダーへ展開し、更新専用バッチが旧版をバックアップ→通常停止→`.env`とバックアップを安全に引継ぎ→新版を起動する「横並び更新」を推奨する。固定Docker volume（`budget-pilot-db-data`）のため、新フォルダーを先に通常起動するとダミー`.env`と既存DB認証が不一致になる点、および旧新同時起動の競合を必ず防ぐ。
- **Dex回答**: `docs/handoff/P2_Dex_Instructions/v1_1_update_strategy_response.md`
- **次の判断**: Kazumaxが方式を了承後、Air(P1)が更新ZIP／更新バッチのBlueprintを作成し、危険領域の完全プロセスへ進む。

## Cycle 41: 選手強化費様式2-4 原本一致是正（Take2・P4 OK・軽いExcel確認待ち）

- **状態**: P4差し戻しNG2件（実生成帳票E2EでU11未検証／余剰楕円検査がrow6-9限定でP2必須のrow6-17全体を見ていない）を、`ExcelExportServiceCycle41Test.java`のみの修正で是正。テンプレート・`ExcelExportService`本体・DB・保存・金額計算・他のテストは無変更。実際に生成した出力ブックでU11もD11と同じ原本一致文字列（`\n\n`区切り・`□`不在）であることを確認し、余剰楕円検査をcol37-39・row6-17全体へ拡張（row6-9=今回除去した4個、row10-17=既存pruneStrayEllipses24が削除する想定8個）して0個であることを確認。テスト後にDBを直接確認しロールバックを確認済み。mvn test全件成功。`app.version=v1.08`（テストコード変更に伴い更新）。
- **P1設計書**: `docs/handoff/P1_Air_Blueprint/cycle_41_strict_original_audit_fix.md`
- **P2指示書**: `docs/handoff/P2_Dex_to_CC/cycle_41_strict_original_audit_fix.md`
- **P3報告(Take1)**: `docs/handoff/P3_CC_to_Dex/cycle_41_strict_original_audit_fix.md`
- **P4差し戻し**: `docs/handoff/P4_Rollback/cycle_41_strict_original_audit_fix.md`
- **P3報告(Take2)**: `docs/handoff/P3_CC_to_Dex/cycle_41_strict_original_audit_fix_take2.md`
- **P4レビュー(Take2)**: `docs/handoff/P4_Dex_Review/cycle_41_strict_original_audit_fix_take2.md`
- **次担当**: Kazumax。様式2-4の見出しと選択丸をExcelで軽く目視確認する。

## Cycle 42: 新原本の競技名・団体名空欄是正（P4 OK・軽いExcel確認待ち）

- **状態**: P2確定の5セル（様式2-3 V1、選手強化費2-4 A4、ふるさと2-4/様式2-5 D5、様式2-6 G5）へ、旧原本(`e8b69e4^`)実測値をそのまま`writeSafe()`で書込み。定数3個で一元管理。A4は左右共有のためシート生成ごとに1回だけ書く設計。実生成Excelでの5セル完全一致検査＋対象外回帰（トップチーム2-4の安全停止維持、様式2-7の空欄複製維持）を新規テスト7件で確認、全PASS。**Docker全体実行で無関係な既存失敗1件を検出**（`ExcelExportServiceTest.annualClosingBook_form24to26_printSettingsUnchangedByHotfix`、FORM_26のscale期待値89 vs 実装92の不一致）。Cycle 42適用前のベースラインでも同一失敗が再現することを確認済みで、今回の変更が原因ではない。Cycle 42のスコープ外のためCCは修正せず、Dexへ切り分け・対応方針の判断を依頼。`app.version=v1.09`。
- **P1設計書**: `docs/handoff/P1_Air_Blueprint/cycle_42_template_identity_blanks.md`
- **P2指示書**: `docs/handoff/P2_Dex_to_CC/cycle_42_template_identity_blanks.md`
- **P3報告**: `docs/handoff/P3_CC_to_Dex/cycle_42_template_identity_blanks.md`
- **P4判定**: 機能実装はOK。新原本の様式2-6は実測92%であり、89%を期待する既存テストがCycle38以前のまま残っていることをDexが独立確認した。実装を89%へ戻すのではなく、Cycle43でテスト期待値を92%へ是正して全件成功へ戻す。詳細: `docs/handoff/P4_Dex_Review/cycle_42_template_identity_blanks.md`。
- **次担当**: Air(P1)。Cycle43の「様式2-6印刷倍率テスト期待値是正」Blueprintを作成する。ZIP作成・配布はCycle43のP4 OKまで禁止。

## Cycle 43: 様式2-6印刷倍率テスト期待値是正（Take2・P4再レビュー待ち）

- **状態**: P2確定どおり、アプリ内原本の様式2-6を実測し倍率92%・印刷範囲`A1:AN53`を再確認（P2記載と一致）。`ExcelExportServiceTest.java`のJavadocコメントと`annualClosingBook_form24to26_printSettingsUnchangedByHotfix`の2-6アサーションのみを89%→92%へ是正。ファイル内の他の`89`該当箇所は無し。`app.version`をv1.09→v1.10へ更新。**Docker検証について**: 作業中にDocker Desktopが起動時エラー（`%LOCALAPPDATA%`配下の壊れたUnix socket特殊ファイルが削除不能）で繰り返しクラッシュしたが、該当ディレクトリを退避しKazumax許可のもと再起動して復旧した。復旧後、Docker pilot内（正しいホスト名は`db`。過去handoffの「budget-pilot-db」表記は誤りだったため訂正）で、変更前(89%期待)の既知失敗再現→変更後(92%期待)の単体テスト成功→全件`mvn test`成功（ERROR/FAILUREなし）の3段階をすべて実施・確認した。**Take2**: P4差し戻し（`CURRENT_STATUS.md`末尾の余分な空行1件、共有作業ツリーへの`git checkout`使用）に対応。文書のみを是正し、製品コード・テスト期待値・版番号(v1.10のまま)は無変更。`git diff --check`（作業ツリー全体）は実質無出力（CRLF情報以外の指摘0件）を確認。
- **P1設計書**: `docs/handoff/P1_Air_Blueprint/cycle_43_form26_print_scale_test_alignment.md`
- **P2指示書**: `docs/handoff/P2_Dex_to_CC/cycle_43_form26_print_scale_test_alignment.md`
- **P3報告(Take1)**: `docs/handoff/P3_CC_to_Dex/cycle_43_form26_print_scale_test_alignment.md`
- **P4差し戻し**: 製品変更・全件テストはOK。ただしcommit `a10f5c5`に対する`git diff --check`で`CURRENT_STATUS.md`末尾の余分な空行1件を検出し、P3報告の「無出力」と矛盾。共有作業ツリーを一時的に`git checkout`で上書きした手順も再発禁止とする。文書だけを最小是正し、Take2でP4再レビューする。詳細: `docs/handoff/P4_Rollback/cycle_43_form26_print_scale_test_alignment.md`。
- **P3報告(Take2)**: `docs/handoff/P3_CC_to_Dex/cycle_43_form26_print_scale_test_alignment_take2.md`
- **次担当**: Dex(P4)。Take2の再レビューを行う。ZIP作成・配布はP4 OKまで禁止。

## Current Cycle

- Cycle 43 (Form2-6 Print Scale Test Alignment) - Take2完了、Dex(P4)再レビュー待ち
- Cycle 42 (Template Identity Blanks) - P4 OK、軽いExcel確認待ち。全体テストの旧期待値不一致はCycle43で是正
- Cycle 41 (Strict Original Audit Fix) - Take2 P4 OK、軽いExcel確認待ち
- Cycle 40 (UI Physical Lock / Post-P4 Strict Original Audit) - 原本不一致2件はCycle41で是正済み
- Cycle 39 (Furusato Template Alignment) - P4 OK、軽いExcel確認待ち
- Cycle 38 (Official Template Migration) - Stage1/Stage2 Take2 P4 OK、軽いExcel確認待ち
- Cycle 37 (UI & Annual Validation) - P4 OK、配布ZIP再作成済み、Kazumax実機確認待ち
- Manual_Opt - 完了（共通テンプレート同期済み）
- v1.1 Update Strategy - Dex(P2)回答済み、Kazumax方針了承待ち

## 次の担当

- **Dex**: Cycle43 Take2のP4再レビューを行う。
- **Kazumax**: Cycle41の様式2-4をExcelで軽く目視確認する。Cycle38とCycle39の選択丸、およびCycle37の配布ZIP実機確認とあわせ、最終統合の可否を判断する。
- **Kazumax / Air**: `v1_1_update_strategy_response.md` の横並び更新方式を確認し、了承後にAirが実装Blueprintを作成する。

## 今回読むべきファイル

1. `AGENTS.md`
2. `docs/PROJECT_RULES.md`
3. 担当に応じた各種handoffファイル（Cycle43 Take2は `P4_Rollback/cycle_43_form26_print_scale_test_alignment.md`）

## Stop Conditions

- `mapper/*.xml` 等のDBスキーマ変更や保存ロジック変更は行わない。
- 復元時に `backup_before_restore_...` の自動取得が失敗した場合、**絶対に**復元処理へ進んではならない。（別Cycle）
- `docker compose` の `db` コンテナ以外に対してコマンドを発行してはならない（ホストDBへの接続禁止）。
- `git reset --hard` / `git restore .` / `git clean` の自動実行禁止
- ホストMySQLの認証情報を聞かない・入力しない・接続しない
- Git履歴書換え・force pushは別途明示承認なしに実行しない

## 履歴アーカイブ
- 古い進捗や過去サイクルの読み物一覧は `docs/handoff/STATUS_ARCHIVE.md` および各 handoff フォルダを参照
