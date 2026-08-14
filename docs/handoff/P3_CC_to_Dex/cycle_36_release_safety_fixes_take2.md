# [C36: CC(P3) ⇒ Dex(P4) Take2] 提出漏れ・金額漏れ防止ガード — 差し戻し対応報告

`docs/handoff/P4_Rollback/cycle_36_release_safety_fixes.md` のNG-1・NG-2だけを最小修正した。良い点として挙げられたF-1/F-2/F-4/F-5、pilot DBの`[コピー] 強化練習`(id=195)には一切触れていない。Mapper/SQL/DB schema/`書類.xlsx`/金額計算/セル座標/印刷設定/Docker/バッチ/ZIP/版番号(`app.version=v1.0.18`のまま)も変更していない。

## 変更ファイル一覧（Take1 commit `97d6d20` からの差分）

- `src/main/java/com/miyazaki/icehockey/budgetsystem/controller/ActivityController.java`
- `src/main/resources/templates/activity/list.html`
- `src/test/java/com/miyazaki/icehockey/budgetsystem/controller/ActivityControllerExportCapacityTest.java`（既存4テストへactiveUserスタブ追加。理由は下記参照）
- `src/test/java/com/miyazaki/icehockey/budgetsystem/controller/ActivityControllerReleaseSafetyCycle36Take2Test.java`（新規）
- `src/test/java/com/miyazaki/icehockey/budgetsystem/controller/ExportControllerReleaseSafetyCycle36Test.java`（NG-2の不足ケース追加）
- `docs/handoff/CURRENT_STATUS.md`

`git diff 97d6d20 --stat -- src/` で上記5ファイル（+新規テスト1件）以外に差分がないことを確認済み。

## NG-1対応: legacy Excel URL 3経路へ操作ユーザー未設定ガードを追加

`ActivityController`に`UserSettingService`を注入し、`isUsableActiveUser()`ヘルパー（`ExportController`と同じ基準：activeUser非null・氏名`isBlank()`でない・電話番号`isBlank()`でない）を追加した。以下3経路すべてで、**Content-Type/header設定・preflightCapacity・ExcelExportService呼出しより前** にこの検査を行い、未設定なら`/activity`へ現在の絞り込み条件（year/budgetTypeId/month/targetCategory/projectName）を保持したままredirectし、`error=user_required`を付与する。

- `GET /activity/{id}/export` → `/activity?error=user_required`
- `GET /activity/export/year` → `/activity?year=...&error=user_required`（既存の絞り込み条件を`activityRedirectUrl`で保持）
- `GET /activity/export/annual` → `/activity?year=...&error=user_required`（同上）

`activity/list.html`に`error == 'user_required'`のエラー文言（通常出力画面と同じ文言）を追加した。設定済みユーザーの場合の既存出力・容量チェック・ファイル名・Excel処理は一切変更していない。

## NG-2対応: F-3受入テストの不足ケースを追加

- `ExportControllerReleaseSafetyCycle36Test.java`: 通常downloadの氏名空白（新規）、年度末downloadのnull・氏名空白・電話空白（3件新規）を追加。既存の通常download null・電話空白、年度末preview nullと合わせ、P2指示書必須の「null/氏名空白/電話空白の各場合」を通常・年度末の両方で網羅した。
- `ActivityControllerReleaseSafetyCycle36Take2Test.java`（新規）: legacy 3経路それぞれについて、null・氏名空白・電話空白でExcelExportServiceが一度も呼ばれずredirectすること、設定済みユーザーでは既存経路（HTTP 200）へ進むことを確認する8テストを追加した。

全テストで「response header設定前・Excel service呼出し0回」を`verifyNoInteractions(excelExportService)`で明示的に確認している。

## 既存テストへの影響と対応

`ActivityControllerExportCapacityTest.java`は`UserSettingService`を元々`@MockitoBean`していたが未スタブだった。NG-1追加によりデフォルトの`null`が返り、既存4テスト（容量超過・成功パターン検証）がすべて`user_required`redirectへ変わってしまうため、`@BeforeEach`で有効な操作ユーザーをスタブするよう修正した（本来の容量超過検証という目的は変更していない）。

## テスト結果

- **`.\mvnw.cmd -q -DskipTests compile`**: 成功。
- **`mvn test`（Docker pilot、`SPRING_DATASOURCE_URL/USERNAME/PASSWORD`を明示指定して実行）**: **全104件、失敗0件、エラー0件で成功（exit code 0）**。テストクラス17件（Take1の92件から12件増）。
- **Docker pilot実出力での確認**（`docker compose up -d --build app`で再ビルド・再起動）:
  - `GET /activity/122/export?form=2-4`（active_user_id=1が設定済み）: HTTP 200、正常なxlsx（約1.9MB）を取得。
  - `GET /activity/export/year?year=2026`・`GET /activity/export/annual?year=2026`（同、設定済み）: HTTP 500。原因はNG-1ではなく、pilot DBの`[コピー] 強化練習`(id=195)が年度2026の全件対象に含まれ、既存のF-5(`preflightOfficialProjectNames`)が`NonOfficialProjectNameException`を投げているため（Take1でDex(P4)が「現在の動作は正しい」と評価済みの挙動と同一）。legacy経路はController側で個別にcatchしていないため500になるが、不正な帳票（○の位置ズレ等）は生成されない。stack traceで`ActivityController.exportAnnual`→`exportAnnualClosingBook`→`buildAnnualClosingWorkbook`→`preflightOfficialProjectNames`の順で例外が発生していることを確認し、NG-1の変更が原因でないことを検証した。
  - `system_settings.setting_value`を一時的に`9999`（存在しないユーザーID）へ変更し「未設定」を模擬したところ、3経路すべてが`/activity?...error=user_required`へ302リダイレクトすることを確認。確認後`1`へ復元し、`system_settings`の内容が実行前後で同一であることを再確認した。DBのNOT NULL制約上、直接NULLへは書き換えられないため、この方法で模擬した。
  - バージョンバッジ`v1.0.18`を確認。

## CCクルーセルフレビュー結果

Take1と同様、自主的にCCクルーレビューを実施した。

- 観点1（NG-1の網羅性）: 3経路すべてでガードがExcel service呼出しより確実に前にあり、DB書込み・金額計算には触れていないことを確認。
- 観点2（NG-2の網羅性）: 通常・年度末downloadのnull/氏名空白/電話空白、legacy 3経路の同3パターン+成功パターンがすべてテストされていることを確認。
- 観点3（禁止事項の遵守）: 宣言済み5ファイル（+新規テスト1件）以外に差分がないこと、id=195・版番号・Mapper/SQL/Excelテンプレート/Dockerに一切触れていないことを確認。

**総合判定: 採用**。重大な問題なし。

## commit / version

- `app.version`: `v1.0.18`のまま。
- commit hash: （このファイルのcommit後に追記）

## Dex(P4)への申し送り事項

- `GET /activity/export/year`・`GET /activity/export/annual`が、pilot DBに存在する`[コピー] 強化練習`(id=195)を含む年度対象でF-5により500になる件は、Take1のP4レビューで「現在の動作は正しい」と評価済みの挙動であり、今回のTake2では変更していません（禁止事項どおりid=195には触れていません）。念のため、legacy経路での500応答（不正な帳票は生成されない）で問題ないか、改めてご確認をお願いします。
- ZIP作成・版番号変更は、指示書どおりこのTake2でも行っていません。
