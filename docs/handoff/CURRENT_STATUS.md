# CURRENT STATUS

> **共通マニュアル整理（2026-08-14）完了**
> `manuals/AI_TEAM_WORKFLOW.md` は廃止し、有用な役割・通常/危険タスク分岐・Air非実装原則を `manuals/WORKFLOW_RULES.md` へ統合済み。`docs/handoff/WORKFLOW_RULES.md` はプロジェクト固有のルールなので削除しない。以後の詳細追加読みは `manuals/WORKFLOW_RULES.md` のみを使う。

> **2026-08-14 P4更新 — Cycle 36 Take3: OK**
> legacy 3経路のコピー名はExcel生成前に302 `error=non_official_name` で停止し、年度2経路の責任者未設定テストも網羅済み。画面版番号は `v1.00` へ更新し、初見利用者チェックリストDOCXを準備済み。現在はこのPCでの確認待ち。ZIP作成・同梱・展開試験は、確認合格後にのみ行う。

> **Kazumax相談用の全体像**: `docs/handoff/KAZUMAX_PROJECT_ROADMAP.md` に、いま・次・その次の進め方とAir/Dex/CCの役割をまとめた。技術的な正本は各Cycleのhandoffを優先する。

## Cycle 39: ふるさと新原本対応（CC Take2完了・Dex(P4)再レビュー待ち）

- **状態**: P4 NG指摘2件を是正。(1) アプリ内ふるさと2-4テンプレートの`xl/drawings/drawing2.xml`から、公式原本にない印刷範囲外楕円4個(col=38, id=2-5)をXML要素単位で除去し、実測どおり選択丸6個のみに一致することを確認。選手強化費2-4・外部公式原本には触れていない。(2) `ExcelExportServiceCycle39Test`へ`@Transactional`を付与し、区分3・`訪問`の新規保存（`ProjectService.saveProject()`実呼び出し）→ふるさと2-4出力までを実データE2Eで検証（成年男子/少年女子の男女振り分け、超過費目の安全停止を含む）。テスト終了時に自動ロールバックされ、Docker pilot DBへコミットされないことをテスト後に直接確認済み。mvn test全件成功。`app.version=v1.05`。
- **P1設計書**: `docs/handoff/P1_Air_Blueprint/cycle_39_furusato_template_alignment.md`
- **P2指示書**: `docs/handoff/P2_Dex_to_CC/cycle_39_furusato_template_alignment.md`
- **P3報告(Take1)**: `docs/handoff/P3_CC_to_Dex/cycle_39_furusato_template_alignment.md`
- **P4差し戻し**: `docs/handoff/P4_Rollback/cycle_39_furusato_template_alignment.md`
- **P3報告(Take2)**: `docs/handoff/P3_CC_to_Dex/cycle_39_furusato_template_alignment_take2.md`
- **次担当**: Dex(P4)。Take2の再レビュー。

## Cycle 38: 新原本移行・ガソリン単価18円（Stage2 Take2完了・Dex(P4)レビュー待ち）

- **状態**: Stage1はTake2(commit `e28f2e5`)でDex(P4) OK。Stage2（新Excel原本12シートへの全面移行）を実装。選手強化費2-4の選択丸12個を、Kazumaxが追加保存した最新公式原本から実測・機械移植して復元した（Take2）。座標は新規計算せず移植元のまま。mvn test全148件成功。`app.version=v1.03`。**区分2/3の新規入力・出力有効化、配布ZIP作成は、区分別2-4対応をP4 OKとするまで引き続き禁止。** 追加監査（トップチーム／ふるさとの2-4誤出力、ふるさと`訪問`未対応）の詳細は `docs/handoff/P4_Dex_Review/cycle_38_template_delta_audit_20260831.md`、対応はCycle 39で実施。
- **P3報告(Stage2)**: `docs/handoff/P3_CC_to_Dex/cycle_38_official_template_migration_stage2.md`
- **P4差し戻し(Stage2 Take2)**: `docs/handoff/P4_Rollback/cycle_38_official_template_migration_stage2.md`
- **P3報告(Stage2 Take2)**: `docs/handoff/P3_CC_to_Dex/cycle_38_official_template_migration_stage2_take2.md`
- **次担当**: Dex(P4)。選択丸復元Take2のレビュー（目視確認はKazumax軽い確認として申し送り済み）。

## Cycle 37: UIと年度末出力の安全停止（P4 OK・配布ZIP再作成済み・Kazumax実機確認待ち）

- **状態**: Dex(P2)承認の指示書に従い実装、実機動作確認済み。Kazumax指示で配布ZIP再作成済み。
- **ZIP報告**: `docs/handoff/P3_CC_to_Dex/delivery_zip_v1_00_recreation.md`
- **次担当**: Kazumax。Docker初回起動試験・Explorer展開・チェックリストDOCXの実機確認。

## マニュアル最適化・大統合タスク（Dex担当）

- **状態**: 複数ファイルに重複して散らばるチームルールを一本化。Blueprint作成済み。
- **次担当**: Dex。不要ファイルの削除と統合実装を完了させること。

## Current Cycle

- Cycle 39 (Furusato Template Alignment) - CC(P3) Take2完了、Dex(P4)再レビュー待ち
- Cycle 38 (Official Template Migration) - Stage1 P4 OK、Stage2 Take2（選択丸復元）完了、Dex(P4)レビュー待ち
- Cycle 37 (UI & Annual Validation) - P4 OK、配布ZIP再作成済み、Kazumax実機確認待ち
- マニュアル最適化タスク - Dex 作業待ち

## 次の担当

- **Dex**: Cycle 39 Take2のP4再レビュー、およびCycle 38 Stage2 Take2（選択丸復元）のP4レビュー。
- **Kazumax**: Cycle 37の配布ZIP実機確認。Cycle 38 Take2の選択丸重なりの軽い目視確認（P3報告5章）。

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
