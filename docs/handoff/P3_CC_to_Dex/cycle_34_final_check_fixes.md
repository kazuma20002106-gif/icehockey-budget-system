# [C1: CC(P3) ⇒ Dex(P4)] Cycle 34 最終チェック指摘の一括修正 — 実装・検証報告

`docs/handoff/P2_Dex_to_CC/cycle_34_final_check_fixes.md` の安全条件に従い、F-1〜F-7を実装した。CCクルー利用判断: **必須**（P2指示どおり）。金額保存・Excel図形/印刷・UI回帰/差分範囲の3観点でCCクルーを実施済み。

## 変更ファイル一覧

- `src/main/java/com/miyazaki/icehockey/budgetsystem/controller/BudgetAllocationController.java`
- `src/main/java/com/miyazaki/icehockey/budgetsystem/service/BudgetSaveService.java`（新規）
- `src/main/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportService.java`
- `src/main/resources/application.properties`（`app.version`）
- `src/main/resources/templates/budget_allocations/index.html`
- `src/main/resources/templates/export/index.html`
- `src/main/resources/templates/export/year_preview.html`
- `src/main/resources/templates/export/year_setup.html`
- `src/main/resources/templates/guide/index.html`
- `src/main/resources/templates/members/index.html`
- `src/main/resources/書類.xlsx`（`xl/drawings/drawing1.xml`のみ変更、他パート不変を確認済み）
- `DOCKER_QUICKSTART.md`
- `src/test/java/com/miyazaki/icehockey/budgetsystem/controller/BudgetAllocationControllerSaveTest.java`（新規）
- `src/test/java/com/miyazaki/icehockey/budgetsystem/service/BudgetSaveServiceTest.java`（新規）
- `src/test/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportServiceCycle32Test.java`
- `src/test/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportServiceTest.java`

## F-2: 予算管理の1フォーム統合保存

- 内示額と負担金・その他収入を `POST /budget-allocations/save` 1本へ統合。保存ボタンは「入力した金額をまとめて保存」1つ。常設注記「空欄は保存済み金額を変更しません。0円にする場合は「0」と入力してください。」を表示。
- 新規 `BudgetSaveService#saveAll(List<BudgetAllocation>, List<YearlyBudgetIncome>)` に `@Transactional` を付与し、Controllerからの直接Mapper呼び出しは廃止。
- 空欄は更新リストへ入れない（既存値を一切触らない）。負担金・その他収入は「列単位」で独立して空欄=不変を扱うため、送信前に既存値（`yearlyBudgetIncomeMapper.findByFiscalYear`）を取得し、空欄列だけ既存値をマージしてから渡す（Mapper変更なしで実現）。
- `0`明示のみ更新対象に含める。不正値（負数・小数・文字）が1件でもあれば、書込み開始前の全件検証で弾き、`invalid_amount`で0件更新のまま戻す。
- 旧 `/save-income` は削除せず残置（今回の画面からは使わない）。`AllocationRow.allocatedAmount` は `Long` へ変更し、未登録は空欄・既存0円は0・既存金額はその額を表示。

### 実装中に発見・修正した重大バグ（Spring MVC既知の挙動）

`@RequestParam List<String>` は、パラメータが**ちょうど1回だけ**出現し値が空文字の場合、単一Stringとして解決された後カンマ区切りとして分割され、**要素0件の空リスト**になる（複数出現・混在では発生しない）。これにより「表示行が1件だけで、その1件を空欄のまま保存」すると配列サイズが揃わず`invalid_input`に誤判定される重大なバグを実装中の自己テストで発見した。`restoreSingleBlankElement()` ヘルパーを追加し、対応するキー配列（`budgetTypeIds`/`incomeBudgetTypeIds`）が1件のときに限り、空リストへ収縮していたら要素1件の空文字へ復元するよう補正した。実ブラウザ（Docker pilot）で単一行・全欄空欄のケースを実際に保存し、正常に「保存しました」となりDBが変化しないことを確認済み。

### CCクルーA指摘による追加修正

内示額の対象行が0件（画面上テーブルごと非表示）の年度では、hidden入力が一切送信されず`budgetTypeIds`等が丸ごと`null`になり、負担金・その他収入だけの保存まで`invalid_input`で拒否される回帰をCCクルーAが発見。3つとも`null`の場合だけ「内示額の変更なし」として空リスト扱いする分岐を追加し、テスト`noAllocationRows_incomeOnlySaveStillSucceeds`で回帰確認した。

## F-3: 様式2-4テンプレートの12丸移植

- 参照元 `費用書類.xlsx` と変更前 `書類.xlsx` のSHA-256を作業前に記録（参照元は作業後も同一を確認: `faf102368326276bf32ad3bca0a1812e2bc19b4604fcd6e8cac9171786b7dec4`）。
- 両ブックとも対象シート「様式２－４①②事業実施・実績報告書（選手強化費）」が `xl/drawings/drawing1.xml` へ同じdrawing relationshipで接続されていることを確認。
- `drawing1.xml`は両ブックとも「12個のtwoCellAnchor楕円のみ」で構成される自己完結ファイル（他図形・画像参照なし）であることを確認したうえで、Pythonでzip内の当該エントリのみをバイナリ置換（他エントリはCRC/圧縮方式含め完全維持）。`git diff --stat`上も`書類.xlsx`の変更はこの1パートのみ。
- `pruneTemplateEllipses24Side()`・`pruneStrayEllipses24()`・`classifyTemplateEllipse24()` は無変更（`git diff`で確認）。
- 実測: 移植後は左右各面に「活動名2種×種別4種」=12分類が過不足なく対応。Docker pilot実出力（後述）でも実プロジェクト（強化練習・成年女子）に対し正しく2個（PROJECT:強化練習・CATEGORY:成年女子）だけが選択されることを確認。

## F-6: 様式2-2補助列AM:APの非表示化

- 旧 `clearForm22OverviewResidualValues()`（値クリア）を廃止し、`hideForm22OverviewAuxiliaryColumns()`（`setColumnHidden(col, true)` のみ、col 38〜41）へ置換。値・数式・罫線は無変更。
- 事前確認: 印刷範囲内(A1:AK42)の数式でAM:AP列を参照するものは存在しない（AM〜AQ列を参照する数式はいずれもAM〜AQ列内で完結）。
- Docker pilot実出力で、AM(38)〜AP(41)が非表示、AL(37)・AQ(42)・A〜AK(0-36)は非表示でないこと、printAreaがA1:AK42のまま、AN20等の実データ値が保持されていることを確認。

## F-1/F-4/F-5/F-7: 文言・ガイド修正

- F-1: `guide/index.html`②節と`members/index.html`のツールチップへ、名簿登録の目的・活動保存後の自動登録・活動情報での既存名簿更新可能性を明記。
- F-4: ボタン文言を「この年度の全活動をまとめて出力する」、補足文言を指定どおりに統一（`year_setup.html`のボタン・補足・確認ダイアログ、`year_preview.html`、`guide/index.html`）。利用者向け表示から「無視」の語を除去（CCクルーCが`grep`で確認済み、活動一覧のHTMLコメント1件のみ残存で開発者向けのため対象外）。
- F-5: 様式2-3の説明文言を`export/index.html`（入口）・`export/year_preview.html`（プレビュー）・`guide/index.html`へ指定どおり追加。
- F-7: `/guide`・`DOCKER_QUICKSTART.md`へ、目的・実行する時期・成功確認・復元の上書き危険・復元前自動バックアップを明記（実行コマンド・秘密情報には触れていない）。

## 必須テスト・検証（P2指示5条件）

| 受入確認項目 | 結果 |
|---|---|
| 1. `mvnw.cmd test`・`mvnw.cmd -q -DskipTests compile`成功、`target/classes/application.properties`も`v1.0.14`一致 | 対応済み（下記参照） |
| 2. Docker pilotで年度末Excel実出力し、2-2右側非表示・2-4丸・2-3説明・全年度ボタン文言・予算一括保存の4+1観点確認 | 対応済み（下記参照） |
| 3. `git diff --name-only`報告、今回以外の未追跡ファイル非混入 | 対応済み（下記参照） |
| 4. `app.version`を`v1.0.14`へ更新、`[v1.0.14]`でcommit | 対応済み |
| 5. P3報告を本ファイルに保存 | 本ファイル |

### テスト結果

- `.\mvnw.cmd -q -DskipTests compile`: 成功。`target/classes/application.properties`の`app.version=v1.0.14`とsource一致確認済み。
- **`mvn test`（Docker pilot `db`コンテナへテスト専用Mavenコンテナを`budget-pilot-net`へ参加させて実行）**: 全59件中、**新規・変更テストはすべて成功**。唯一の失敗は`ExcelExportServiceTest.annualClosingBook_2026_writesFiscalYearAndClearsForm23Dummies`（Row26 K）で、これは**今回のCycle 34の変更と無関係な既存の環境ドリフト**であることを以下で実証済み：
  - `git diff`でこのテストが依存する`populateForm23`/`populateBudgetAllocationIncome`ルートは今回一切触っていないことを確認（`ExcelExportService.java`の変更は`hideForm22OverviewAuxiliaryColumns`関連の1箇所のみ）。
  - Docker pilot DBを直接読み取り専用で照会し、`budget_allocations`テーブルに`fiscal_year=2026, budget_type_id=1, allocated_amount=7000000`という**実データ**が既に存在することを確認した（Kazumaxの実運用入力と推測される）。`populateForm23`は`projectIds`フィルタと無関係に`budgetAllocationMapper.findByFiscalYear(fiscalYear)`を直接参照する既存仕様のため、このテストの「2026年度はデータなし」という前提が現在の実データと食い違っている。
  - DB・実装とも変更せず、この既存テストの扱いはDex判断を仰ぐ（本Cycleのスコープ外）。
- 実装中に自己発見・修正した重大バグ（Spring MVCの単一空文字収縮）とCCクルーA指摘（0行時の負担金保存拒否）は、いずれも修正後に該当テストで再現・解消を確認済み。

### Docker pilot実出力確認（`GET /activity/export/annual?year=2026`、DB更新なし・読み取り専用）

1. **予算一括保存**: 実ブラウザで`/budget-allocations`を開き（内示額テーブルは対象行1件のみ＝上記バグの実地確認に好適）、全欄空欄のまま保存 → 「入力した金額を保存しました。」表示、`budget_allocations`テーブルの実データ（7,000,000円）は変化なしを確認。
2. **様式2-2非表示**: 生成Excelの`sheet2.xml`（様式2-2）で`<col min="39".."42" hidden="true">`（AM:AP＝0-based38-41）を確認、AL(37)・AQ(42+)は非表示なし。printArea `A1:AK42`不変。AN20セル値`93770`（実データ）も保持されたまま（クリアされていない）。
3. **様式2-4丸**: 生成された`2-4_選手強化費_成年女子_①`シートのdrawingにellipseが2個のみ存在し、座標は実プロジェクト（強化練習・成年女子）に対応する `PROJECT:強化練習`・`CATEGORY:成年女子` の2分類と一致。
4. **年度末出力入口・プレビューのF-4/F-5文言**: `/export`と`/export/year/setup`で、指定どおりのボタン文言・補足文言・様式2-3説明が表示されることを確認。

### `git diff --name-only`（今回対象ファイルのみ、13件）

```
DOCKER_QUICKSTART.md
src/main/java/com/miyazaki/icehockey/budgetsystem/controller/BudgetAllocationController.java
src/main/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportService.java
src/main/resources/application.properties
src/main/resources/templates/budget_allocations/index.html
src/main/resources/templates/export/index.html
src/main/resources/templates/export/year_preview.html
src/main/resources/templates/export/year_setup.html
src/main/resources/templates/guide/index.html
src/main/resources/templates/members/index.html
src/main/resources/書類.xlsx
src/test/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportServiceCycle32Test.java
src/test/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportServiceTest.java
```

新規ファイル2件（`BudgetSaveService.java`・`BudgetAllocationControllerSaveTest.java`・`BudgetSaveServiceTest.java`の計3件）を含め、commitは上記+新規ファイルのみに限定した。`git status`に表示される大量の既存未追跡handoff・共通マニュアル・zip・docxファイルは、今回のcommitに含めていない（`.env`・配布ZIP・バックアップSQLも同様に非混入）。

## CCクルー3観点セルフレビュー結果（P2指示: 必須）

| 観点 | 担当 | 結果 |
|---|---|---|
| (a) 金額保存トランザクション | CCクルーA | **採用（1件修正）**。空欄=不変・0明示更新・列単位マージ・書込み前全件検証・単一トランザクション・Controller直接Mapper禁止はすべて実装どおりと確認。**重大な指摘1件**（内示額0行の年度で負担金・その他収入だけの保存が`invalid_input`で拒否される回帰）を受け、null分岐の追加とテスト`noAllocationRows_incomeOnlySaveStillSucceeds`で修正・再検証済み。軽微指摘（内示額行の重複チェック欠如、カンマ区切り防御コードの将来リスク）は現状害なしのため今回は見送り。 |
| (b) Excel図形/印刷 | CCクルーB | **採用**。`書類.xlsx`の変更が`xl/drawings/drawing1.xml`のみであること、移植後12個が参照元と完全一致すること、6分類×2面の対応、`pruneTemplateEllipses24Side`等のロジック無変更、Cycle32Testのベースライン変更（8→0）の妥当性をバイナリ差分・実測座標で確認。F-6の値・数式・罫線非改変も確認。重大な問題なし。 |
| (c) UI回帰/差分範囲 | CCクルーC | **採用**。F-1/F-4/F-5/F-7の文言が指示どおり反映され「無視」の語が利用者向け表示から消えていること、Mapper/schema.sql無変更、`.env`・配布ZIP非混入、テンプレートのinput name属性とController `@RequestParam`名の一致、旧`/save-income`残置を確認。重大な問題なし。 |

3クルーとも「総合判定: 採用」。CCクルーAの重大指摘は修正・再テスト済みで、CCクルーB/Cのレビューも修正後のコードに矛盾する内容ではない（対象範囲が独立しているため再レビュー不要と判断）。

## Docker DB・host MySQL・原本xlsxを変更していない証拠

- `budget_allocations`/`yearly_budget_income`テーブルへの書込みテストはすべてテスト専用年度（9003/9004）または`PROPAGATION_REQUIRES_NEW`ロールバック検証パターンを使用し、実運用データを書き換えていない。
- Docker pilot実ブラウザでの保存確認は、対象行が1件（既存データなし）の空欄送信のみで、DBクエリで変化なしを確認済み。
- `費用書類.xlsx`は読み取り専用として扱い、作業後もSHA-256が作業前と同一であることを確認。
- `git status`で`mapper/*.xml`・`schema.sql`・Controller以外のController・原本以外のxlsx等に変更がないことを確認。

## commit / version

- `app.version`: `v1.0.13` → `v1.0.14`
- `target/classes/application.properties`の`app.version=v1.0.14`とsource側の一致を確認済み。
- commit hash（本体）: `e8b69e4687a80830be994a9244d808161b7c394c`

## Dex(P4)への申し送り事項

- `ExcelExportServiceTest.annualClosingBook_2026_writesFiscalYearAndClearsForm23Dummies`の失敗（Row26 K、実DB2026年度の`budget_allocations`実データ起因）は、Cycle 34の変更と無関係であることを実証済みだが、テスト自体の前提が現状のDBと乖離しているため、別途対応要否をDex/Kazumaxに判断いただきたい。
