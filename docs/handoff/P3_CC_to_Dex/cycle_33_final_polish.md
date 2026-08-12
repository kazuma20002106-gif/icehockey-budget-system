# Cycle 33: 最終リリース前調整（印刷確実化・未入力UI） — P3実装・検証報告

[C1: CC(P3) ⇒ Dex(P4)]

`docs/handoff/P2_Dex_to_CC/cycle_33_final_polish.md` の指示どおり実装した。Mapper・schema.sql・DB保存処理・原本xlsx・金額計算・様式2-4〜2-6のCycle32印刷設定/人数上限/図形削除/宿泊費内訳ガード・`/export`や年度末出力の既存ルーティングには一切触れていない。

## 変更ファイル一覧

- `src/main/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportService.java`
- `src/main/java/com/miyazaki/icehockey/budgetsystem/controller/DashboardController.java`
- `src/main/resources/templates/dashboard/index.html`
- `src/main/resources/application.properties`（`app.version`）
- `src/test/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportServiceTest.java`（既存ファイルへ追記）
- `src/test/java/com/miyazaki/icehockey/budgetsystem/controller/DashboardControllerBudgetEnteredTest.java`（新規）

## P2指示との差異（重要・2点）

実装前の調査で、P2指示書の記述と実際のコード構造・POIの挙動に差異を発見したため、指示の意図を汲みつつ実装を訂正した。詳細は以下のとおり。

### 差異1: 実装対象メソッドの訂正

P2指示書は「`buildCombinedWorkbook`で原本を開いた後」と記載していたが、調査の結果、様式2-1・様式2-2・様式2-3を実際に生成しているのは`buildCombinedWorkbook`ではなく`buildAnnualClosingWorkbook`（年度末決算ファイル一括出力、`populateForm21`・`populateAnnual221`・`populateForm23`を呼ぶ方）であることを確認した。`buildCombinedWorkbook`はこの3シートを一切参照しない（様式2-4/2-5/2-6と2-2-1のみを扱う）。新規ヘルパー`applyAnnualBasePrintSettings(workbook)`は`buildAnnualClosingWorkbook`冒頭、既存の`disableFitToPage`呼び出しの直後に追加した。

### 差異2: fitToHeightの扱いに関する訂正（最重要）

P2指示は「`printSetup.setFitHeight((short) 1)`は禁止」であり、これは「setFitHeightを一切呼ばない」ことを想定しているように読めた。しかし実測したところ、**setFitHeightを一切呼ばない場合、生成XMLのpageSetup要素にfitToHeight属性が一切出力されず、OOXML仕様上その未指定はデフォルト値の1として解釈される**ことを確認した（`<pageSetup paperSize="9" orientation="portrait" r:id="rId2" fitToWidth="1"/>`のようにfitToHeight属性が省略される）。これは、Cycle 28で修正した「`fitToPage="1"`だが`fitToWidth`/`fitToHeight`が未指定のため実質的に縦1ページへ強制圧縮される」致命的バグと**全く同じ再発パターン**であり、P2の意図（「文字を縦に縮めない」）と正反対の結果になってしまう。

そこで、P2の意図を汲み取り、**明示的に`printSetup.setFitHeight((short) 0)`を呼ぶ**実装へ変更した。実測で、この場合は`<pageSetup ... fitToWidth="1" fitToHeight="0"/>`という明示的なXMLが出力されることを確認済み。`fitToHeight=0`はExcelの慣習で「高さ無制限（何ページになってもよい）」を意味する特別な値であり、「横幅だけ1ページに固定し、縦は勝手に縮めない」というP2の目的そのものを実現する。

## 1. 年度末Excel：2-1〜2-3の横幅をA4 1ページへ固定（実装内容）

`applyAnnualBasePrintSettings(Workbook)` / `applyAnnualBasePrintSettingsForSheet(Workbook, String, String)` を新設し、対象3シートへ以下を設定した。

| シート | 印刷範囲 | 用紙・向き | fitToPage | fitWidth | fitHeight |
|---|---|---|---|---|---|
| 様式２－１ | `A1:AN45` | A4・縦 | true | 1 | **0（無制限）** |
| 様式２－２ | `A1:AK42` | A4・縦 | true | 1 | **0（無制限）** |
| 様式２－３ | `A1:AK35` | A4・縦 | true | 1 | **0（無制限）** |

`sheet.setAutobreaks(true)`も併せて設定した。2-4〜2-6用の既存`applyPrintSettings`（`PrintForm`列挙型、Cycle32実装）とは対象シート集合が完全に別（4-17/21-34 vs 21/22/23）であり、呼び出し順序・共有状態の衝突もない。セル値の書き込みは一切行わない設計。

## 2. ダッシュボード：予算「未入力」と「0円登録済み」の区別（実装内容）

`DashboardController`の`BudgetUsageRow`へ`budgetEntered`フィールド（boolean）を1つ追加し、`allocatedMap.containsKey(key)`で判定した。

- `containsKey`がfalse → `budgetEntered=false`。`remainingAmount`・`usageRate`は計算・設定しない（デフォルト値0/nullのまま）。
- 行が存在し金額0 → `budgetEntered=true`、`allocatedAmount=0`。現行どおり残額・使用率を計算・表示（allocated=0時は使用率なし="-"、これは既存の0除算回避ロジックのまま変更なし）。
- 行が存在し正の金額 → 現行どおり。

`usedAmount`（使用額）は`budgetEntered`の判定より前に常に設定するため、未入力時も現行どおり表示される。

`dashboard/index.html`では、`budgetEntered=false`の行の予算額セルに「未入力」＋`/budget-allocations?year=${year}`への年度付きリンク、残額・使用率セルに「未入力」（`text-muted`）を表示する。赤字色（`text-danger`）・マイナス金額の表示は`budgetEntered=true`側の分岐にのみ存在し、未入力側では一切出力しない。デザインは既存Bootstrapの`text-warning`/`text-muted`のみを使い、新規ボタン・カードは追加していない。Mapper・DB・保存API・金額合算ロジックには一切触れていない。

## 必須テスト・検証

### Excel印刷設定

新規`ExcelExportServiceTest#annualClosingBook_form21_22overview_23_printSettingsFixWidthOnly`で、様式2-1/2-2/2-3の印刷範囲・A4・縦向き・`fitToPage=true`・`fitWidth=1`・**`fitHeight=0`が明示されていること**（単に「検証しない」ではなく、OOXML既定値1への後退がないことを仕様として固定）をPOIで検査した。

既存の2-4=84%・2-5=倍率なし・2-6=89%かつ`fitToPage=false`（`ExcelExportServiceCycle32Test.java`）、2-2-1×3の既存印刷設定・数値セル、既存の年度末数値整合テスト（`annualClosingBook_2026_writesFiscalYearAndClearsForm23Dummies`・`annualClosingBook_realData_hasNoFormulaErrorsAndPreservesLegitimateValues`）はいずれも無変更のまま、Take回帰なく全件成功を確認した。

### ダッシュボード

新規`DashboardControllerBudgetEnteredTest`（`@WebMvcTest`、DB接続なし）で、P2指示の3ケースを検証した。

1. 予算行なし・使用額あり → `budgetEntered=false`、使用額はそのまま表示、使用率はnull、画面本文に「未入力」と「/budget-allocations?year=2026」の両方が含まれることをMockMvcで確認。
2. 予算行あり・0円 → `budgetEntered=true`、`allocatedAmount=0`、`remainingAmount=-3000`（既存計算どおり）、`usageRate=null`（0除算回避、既存どおり）。
3. 予算行あり・正の金額 → `usedAmount=4000`・`allocatedAmount=10000`・`remainingAmount=6000`・`usageRate=40.0`（既存計算と同一）。

Docker pilot実機（既存の稼働中コンテナ、活動1件・「選手強化費/成年女子」に`allocated_amount=0`の明示登録行が既にある状態）で`/dashboard`を実際に確認したところ、`budgetEntered=true`・0円・残額-200,000円という表示になっており、テストの「ケース2（0円明示登録）」の実データ相当であることを確認した（読み取り専用、DB変更なし）。1280px幅・360px幅とも横スクロール・はみ出しは発生しなかった（`document.body.scrollWidth`が`window.innerWidth`を超えないことをJSで確認）。

- **`.\mvnw.cmd -q -DskipTests compile`**: 成功。
- **`mvn test`（Docker pilot `db`コンテナへ、テスト専用Mavenコンテナを`budget-pilot-net`へ参加させてフル実行、認証情報はチャット非表示）**: 全テストクラス・成功（exit code 0、失敗0・エラー0）。既存の全テストクラス（Cycle32関連、Controller系、`ExcelExportServiceTest`の既存2メソッド等）は無変更のまま全件成功を確認。
- **Docker pilotでの版番号確認**: `docker compose up -d --build app`で再ビルド・再起動し、画面のバージョンバッジが`v1.0.10`（更新版）と一致することをブラウザで確認した。

## CCクルー3観点セルフレビュー結果（P2指示: 必須）

| 観点 | 担当 | 結果 |
|---|---|---|
| A: Excel（対象範囲、FitWidth、2-4〜2-6非干渉、数値セル非干渉） | CCクルーA | **採用**。対象メソッド訂正（`buildAnnualClosingWorkbook`）・`fitHeight=0`明示指定の妥当性を、既存Cycle28コメントとの整合性・実測含めて独立確認。対象範囲・disableFitToPageとの非衝突・数値セル非干渉もすべて確認。 |
| B: UI（未入力/0円の区別、年度付きリンク、360px・PC幅） | CCクルーB | **採用**。赤字色・マイナス非表示の二重防御構造、年度付きリンクの正確性、テストの3ケース網羅性、DTO変更の最小性、デザインの控えめさをすべて確認。 |
| C: 回帰（diff範囲、テスト、版番号、DB非更新・未追跡物の混入なし） | CCクルーC | **採用**（軽微指摘1件、対応済み）。変更範囲がP2許可範囲内であること、既存テスト無改変、バージョン一致、compile成功、DB・原本xlsx非更新をすべて確認。軽微指摘としてプロジェクト直下に検証作業中の誤操作によるものと思われる0バイトの空ファイル「-」（Cycle33作業中に生成、Gitには一度もaddされていない）が見つかったため、レビュー後にCCが削除した。 |

3クルーとも「総合判定: 採用」（Cのみ軽微指摘・対応済み）。修正が必要な実装上の問題は0件だった。

## Docker DB・host MySQL・原本xlsxを変更していない証拠

- `git status`・`git diff`で`Mapper`・`schema.sql`・`src/main/resources/excel/`（原本xlsx）・様式2-4〜2-6関連コード（`applyPrintSettings`・`preflightCapacity`・`pruneStrayEllipses24`）・`/export`関連Controllerのルーティングに変更が一切ないことを確認した。
- Docker pilot検証は、既存の稼働中コンテナに対し`docker compose up -d --build app`でアプリだけ再ビルド・再起動し、既存の活動データ（1件）を読み取り専用で表示確認しただけ。新規データの作成・更新・削除は一切行っていない。

## `git diff --name-only` / `git status --short`

変更・新規ファイルは上記「変更ファイル一覧」の6件のみ（P2「変更してよい範囲」に完全に収まる）。既存の大量の未追跡handoffファイル群（Cycle33開始前から存在するもの）には触れていない。

## commit / version

- `app.version`: `v1.0.9` → `v1.0.10`
- `target/classes/application.properties`の`app.version=v1.0.10`とsource側の一致を確認済み。
- commit hash（本体）: `e81f0c4`
- commit hash（docs）: `0ff5284`

## 人間による最終確認（実装後、Kazumax様へお願いする点）

Excelの印刷プレビューで、様式2-1、2-2、2-2-1×3、2-3、2-4、2-5、2-6を確認してください。対象3シート（2-1/2-2/2-3）で横切れがないこと、縦が2ページ以上になっても文字が判読不能なほど縮小されていないこと（`fitHeight=0`により縦は自然改ページされる設計）を最優先で確認をお願いします。
