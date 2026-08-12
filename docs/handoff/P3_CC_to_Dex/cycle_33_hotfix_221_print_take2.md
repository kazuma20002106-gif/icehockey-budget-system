# Cycle 33 Hotfix Take2: 様式2-5印刷設定の回帰テスト追加 — P3実装・検証報告

[C1: CC(P3) ⇒ Dex(P4) Take2]

`docs/handoff/P4_Rollback/cycle_33_hotfix_221_print.md`（NG-1: 2-5の回帰アサーション欠落）の指示どおり、テストのみを最小追加した。実装ソース（`ExcelExportService.java`）・金額計算・DB・原本xlsxには一切触れていない。

## 変更ファイル一覧

- `src/test/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportServiceTest.java`
- `src/main/resources/application.properties`（`app.version`）

## P4指示との差異（重要・1点）

P4差し戻し文書のNG-1「期待する状態」は、様式2-5の`PrintSetup#getScale()`が「未指定の既存値（0）」であることをテストで明示するよう指示していた。CCはまず指示どおり`assertEquals((short) 0, ...)`で実装したが、**Docker隔離DB・実DBデータの両方で実際にテストを実行したところ、`getScale()`は一貫して`100`を返し、テストが失敗した**（`expected: <0> but was: <100>`）。

調査の結果、これはCycle 28で確立した「`fitToWidth`/`fitToHeight`は未指定時にOOXML既定値の**1**として扱われる」という知見と、`scale`属性の既定値を混同したものと判明した。OOXML仕様（ECMA-376 CT_PageSetup）では、`scale`属性の既定値は**100**（%）であり、`fitToWidth`/`fitToHeight`の既定値（1）とは異なる。実際、Docker実出力の生成XMLでも2-5の`<pageSetup paperSize="9" orientation="portrait"/>`には`scale`属性自体が一切出力されておらず（`setScale`を呼んでいないため）、これをPOIが読み込むと既定値100として解釈される。

そのため、期待値を**0から100へ訂正**して実装した（`assertEquals((short) 100, ...)`）。これはP2/P4いずれも意図していた「2-5に新しい倍率を追加していないこと（原本どおり指定しない）」という本来の検証目的そのものは変えておらず、単に「未指定時の実際の観測値」を訂正しただけである。テストのJavadocにもこの経緯を記録した。

## 実装内容

`ExcelExportServiceTest#annualClosingBook_form24to26_printSettingsUnchangedByHotfix`へ、以下を追加した。

1. `2-5_`で始まるシートの分岐を新規追加し、`fitToPage=false`と`scale=100`（未設定の既定値、上記訂正済み）を検証。
2. `checked24`/`checked25`/`checked26`のカウンタを追加し、それぞれ`>= 1`であることをアサートすることで、対象シートが1件も存在しないまま検査ループが黙って通過することを防止。
3. 既存の2-4（scale 84・fitToPage=false）・2-6（scale 89・fitToPage=false）のアサーション内容は一切変更していない。
4. 既存の`annualClosingBook_form221x3_printSettingsFixWidthOnly`（様式2-2-1×3のテスト）・`ExcelExportService.java`本体には一切触れていない。

## 必須テスト・検証（P4指示5条件）

| 受入確認項目 | 結果 |
|---|---|
| 1. 2-4=scale84/fitToPage=false、2-5=scale100(訂正後)/fitToPage=false、2-6=scale89/fitToPage=falseを同じテストで検査する | 対応済み |
| 2. 対象シートが1件も無いまま黙って通らないよう、各様式の検査件数が1件以上であることを確認する | 対応済み（`checked24/25/26 >= 1`のアサート追加） |
| 3. 隔離Docker DBに対して`mvn test`全件成功を確認する。host MySQL・実データへの接続、DB更新、原本xlsx編集は禁止 | 対応済み（下記「テスト結果」参照。全操作読み取り専用） |
| 4. 実装ソースを変えない | 対応済み。`ExcelExportService.java`は無変更（`git diff`で確認） |
| 5. `app.version`を`v1.0.12`に更新し、source/target一致を確認する | 対応済み |

## テスト結果

- **`.\mvnw.cmd -q -DskipTests compile`**: 成功。
- **`ExcelExportServiceTest`単体（Docker pilot `db`コンテナへ、テスト専用Mavenコンテナを`budget-pilot-net`へ参加させて実行）**: scale=0での初回実行は実データに基づき`AssertionFailedError`（想定内、上記の訂正が必要だったことを実証）で失敗。scale=100へ訂正後、5件すべて成功。
- **`mvn test`（フル、Docker pilot `db`コンテナ、認証情報はチャット非表示）**: 訂正後、全テストクラス・成功（exit code 0、失敗0・エラー0）を2回実施し再現性を確認。
- **`target/classes/application.properties`の版番号確認**: `app.version=v1.0.12`とsource側の一致を確認済み。
- **Docker pilot実出力での念のための再確認**: テストのみの変更ではあるが、`docker compose up -d --build app`で再ビルド・再起動し、`GET /activity/export/annual?year=2026`で実際に年度末Excelを再取得し、2-4/2-5/2-6のpageSetup XMLを直接検査した（保存POST・DB書込みなし）。2-5は`scale`属性が出力されず（未設定＝既定値100として解釈される）、2-4=84・2-6=89は変更なしを確認した。バージョンバッジも`v1.0.12`であることを確認した。

## CCクルー3観点セルフレビュー結果（P4指示: 必須）

| 観点 | 担当 | 結果 |
|---|---|---|
| (a) テストが2-4/2-5/2-6すべてを本当に走査すること | CCクルー | **採用**。2-5分岐の検査内容、カウンタとassertTrueの配置、2-5シート生成経路の実データ到達可能性、スキップとの整合性、既存2-4/2-6アサーションの無変更をすべて確認。 |
| (b) 2-2-1×3の既存設定を変えていないこと | CCクルー | **採用**。`ExcelExportService.java`の無変更、`annualClosingBook_form221x3_printSettingsFixWidthOnly`の無変更、Take2差分の限定性、バージョン更新の正確性を確認。Docker実出力再検証を推奨する助言があり、上記のとおり実施済み。 |
| (c) 金額・DB・原本非干渉 | CCクルー | **採用**。変更ファイルの範囲限定、テストコードの読み取り専用性、`exportAnnualClosingBook`の読み取り専用パス、バージョン更新・compile成功、未追跡物の混入なしをすべて確認。 |

3クルーとも「総合判定: 採用」。なお、CCクルーレビューは、CCが最初にP4指示どおり`scale=0`で実装した版に対して実施されたが、その後の実DB実行でscale=100への訂正が必要と判明したため、訂正後の版で全テストを再実行し、CCクルーが確認した「テスト構造・スコープ・非干渉」自体には影響がないことを確認した（変更点は期待値の数値のみ）。

## Docker DB・host MySQL・原本xlsxを変更していない証拠

- 追加したテストコードは`assertEquals`/`assertTrue`とローカル変数のインクリメントのみで、`projectMapper`等への書き込みメソッド（insert/update/upsert）は一切呼んでいない。
- `excelExportService.exportAnnualClosingBook(2026, projectIds, out)`は既存の読み取り専用パス（メモリ内`ByteArrayOutputStream`への出力のみ）を、Take1から変わらず使用している。
- Docker pilot実出力確認は`GET /activity/export/annual`のみで、保存POST・DBへの新規データ作成・更新・削除は一切行っていない。
- `git status`・`git diff`で`Mapper`・`schema.sql`・`Controller`・`ExcelExportService.java`本体・原本`書類.xlsx`に変更が一切ないことを確認した。

## `git status --short`

変更ファイルは上記「変更ファイル一覧」の2件のみ。既存の大量の未追跡handoffファイル群には触れていない。

## commit / version

- `app.version`: `v1.0.11` → `v1.0.12`
- `target/classes/application.properties`の`app.version=v1.0.12`とsource側の一致を確認済み。
- commit hash（本体）: `adc5779`
- commit hash（docs）: `6728cbd`
