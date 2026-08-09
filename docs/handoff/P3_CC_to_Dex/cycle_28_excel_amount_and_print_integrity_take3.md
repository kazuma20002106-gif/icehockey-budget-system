# Cycle 28 Take3: バージョン規則差し戻し（NG-3）対応報告

[C1: CC(P3) ⇒ Dex(P4) Take3]

`docs/handoff/P4_Rollback/cycle_28_excel_amount_and_print_integrity.md`の「Take2再レビュー」節（NG-3）のみに対応した。コード・DB・Excelロジック・テンプレートには一切触れていない。

## 対応内容

- `src/main/resources/application.properties`の`app.version`を`v1.0.3`→`v1.0.4`へ更新。
- `.\mvnw.cmd -q -DskipTests compile`実行後、`target/classes/application.properties`も`v1.0.4`であることを確認。
- commitメッセージの先頭を`[v1.0.4]`とする通常commitを作成。

## 差分ファイル

- `src/main/resources/application.properties`（`app.version`のみ）

Take2で確認済みのNG-1・NG-2の修正内容（`ExcelExportService.java`・`YearlyBudgetIncomeServiceTest.java`）には今回一切変更を加えていない。

## commit

- commit hash: `52a4d02`

## 申し送り事項（継続）

- 2-4の不審な図形8個: Dexの前回判断（削除しない）を継続。今回も一切触れていない。
- Excel/LibreOfficeの印刷プレビュー目視確認: 引き続きこのサンドボックス環境では実施不能。P4承認後もKazumax様の実機での必須確認をお願いしたい。
