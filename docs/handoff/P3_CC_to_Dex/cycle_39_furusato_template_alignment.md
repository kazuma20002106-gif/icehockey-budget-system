# Cycle 39: ふるさと様式2-4対応 P3報告書

## 第0段階実測表（原本: ①宮崎国スポ強化戦略プロジェクト.xlsx、シート「様式２－４　事業実施・実績報告書（ふるさと）」）

原本を読み取り専用でPython(openpyxl/zipfile+ElementTree)により実測。dims=A1:AK40、print_area=$A$1:$AK$40。

| 項目 | 行(0-idx) | 列(0-idx, LEFT / RIGHT=+17) |
|---|---|---|
| 年度 | 2 | col4（両側共有・単一） |
| 事業名（丸のみ、文字上書き不可） | 6 | — |
| 期日 | 8 | col3+colOffset |
| 会場 | 9 | col3+colOffset |
| 宿舎名 | 10 | col3+colOffset |
| 参加人員（男） | 11 | col6+colOffset |
| 参加人員（女） | 11 | col15+colOffset |
| 交通費 | 14 | col3+colOffset |
| 宿泊費（内訳: 単価col8/人数col13/泊数col17+colOffset） | 15 | col3+colOffset |
| 需用費 | 16 | col3+colOffset |
| 役務費 | 17 | col3+colOffset |
| その他（DB項目なし、常に0） | 18 | col3+colOffset |
| 計 | 22 | col3+colOffset |
| 日程及び内容 | 23 | col3+colOffset |
| 事業の成果 | 30 | col3+colOffset |
| 記入責任者氏名・電話番号 | 36 | col0（両側共有） |

丸(ellipse)実測アンカー(from col,row、いずれもrow=6): (3,6)=強化練習L (9,6)=遠征試合L (15,6)=訪問L (20,6)=強化練習R (26,6)=遠征試合R (32,6)=訪問R。性別選択の丸は存在しない（男女人数は数値集計のみ）。

原本のトップチーム用シート「様式２－４　事業実施・実績報告書（トップチーム）」は print_area なし・drawing関係なし（丸自体が存在しない）ことを確認。区分2を様式2-4から完全に締め出す設計（Dex指示どおり）の裏付けとなる。

外部原本ファイルSHA-256（Kazumax編集後）: `45d806851ca803035b7f28dc0aceeb70cd27170041e44f6010dc82a0c615bb3c`（Cycle 38 Take2報告と同一ファイル）。

## Kazumax確認事項への対応

- 男女人数: DBスキーマ変更なし。activityの`target_category`（成年男子/少年男子→男、成年女子/少年女子→女）から全参加人数を該当列へ計上（`populate24SideFurusato`）。
- ふるさとの「その他」費目: DB項目なし。常に`0`固定で出力（推測値なし）。

## 変更ファイル一覧

- `src/main/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportService.java`
  - `SHEET_24_FURUSATO`定数追加
  - `OFFICIAL_PROJECT_NAMES_BY_TYPE`(区分1→強化練習/遠征試合、区分3→強化練習/遠征試合/訪問)、`officialProjectNamesForType`、`UnsupportedBudgetTypeFormException`、`preflightOfficialProjectNames`書き換え
  - `populate24SideFurusato`（新規）、`classifyFurusatoEllipse24`/`pruneFurusatoEllipses24Side`（新規）、`clearSide24Furusato`（新規）
  - `renderForm24Group`（新規の共通ルーティングヘルパー。区分により`SHEET_24`/`SHEET_24_FURUSATO`を選択し、区分2等未対応区分は`UnsupportedBudgetTypeFormException`で安全停止）
  - `exportForm24`・`buildCombinedWorkbook`・`buildAnnualClosingWorkbook`(→`generateActivityFormSheets`)の3経路すべてを`renderForm24Group`経由へ変更（旧: `SHEET_24`固定クローン）
  - `annualFormExcessCostLabels`のふるさと分岐に旅行雑費を追加（旧: 借用料・駐車料・報償費のみでtravelMiscの漏れがあった）
  - `preflightMiscCostSupported`を`preflightCapacity`内部から独立メソッドとして切り出し、`exportForm24`からも直接呼び出すよう変更（CCクルー観点Bで発覚した欠落の是正、詳細は後述）
- `src/main/java/com/miyazaki/icehockey/budgetsystem/controller/ActivityController.java`
  - `save()`: 新規活動は区分1/3のみ許可し、区分別`officialProjectNamesForType`で事業名をサーバー側検証
  - `prepareFormModel()`: 新規活動の補助金区分ドロップダウンを区分1/3に拡張
  - `exportOne()`: `UnsupportedBudgetTypeFormException`のcatch追加、`preflightMiscCostSupported`呼び出し追加（CCクルー是正）
- `src/main/java/com/miyazaki/icehockey/budgetsystem/controller/ExportController.java`
  - 単独/まとめ・年度末プレビュー・年度末ダウンロードの計3箇所で`UnsupportedBudgetTypeFormException`のcatch追加
  - 単独/まとめ出力経路に`preflightMiscCostSupported`呼び出し追加（CCクルー是正）
- `src/main/resources/templates/activity/list.html`, `export/index.html`, `export/year_setup.html`
  - `unsupported_budget_type_form`エラーバナー追加、`non_official_name`バナー文言を区分別正式名に更新
- `src/main/resources/templates/activity/form.html`
  - 事業名`<select>`をJS(`syncProjectNameOptions`)で区分に応じて強化練習/遠征試合/訪問を切替
- `src/main/resources/書類.xlsx`
  - ふるさと2-4シート(`xl/drawings/drawing2.xml`)へ実測した6つの選択丸を移植（既存図形とid非衝突を確認済み）
- `src/main/resources/application.properties`
  - `app.version` `v1.03` → `v1.04`
- テスト
  - `src/test/java/.../service/ExcelExportServiceCycle39Test.java`（新規）: 区分別正式名テーブル、ふるさと丸の選択・分類ロジック
  - `src/test/java/.../controller/ActivityControllerCycle38GasolineAndBudgetRestrictionTest.java`: 新規作成の区分制限を「区分1のみ」→「区分1・3」の新仕様へ更新
  - `src/test/java/.../service/ExcelExportServiceCycle32Test.java`: 区分未設定の合成Projectに`budgetTypeId=1`を明示（後述のNPE修正に伴う既存テスト側の前提更新）

## 実装中に発見・修正した不具合（CCクルーで検出）

1. **NullPointerException（自己検出、mvn test 1回目で発覚）**: `OFFICIAL_PROJECT_NAMES_BY_TYPE`を`Map.of()`で実装したところ、`Map.of()`由来の不変Mapは`get(null)`で例外を投げる（`HashMap`と異なりnullキー非対応）ため、`budgetTypeId`が未設定の活動を検査すると`NullPointerException`で丸ごとクラッシュしていた。`preflightOfficialProjectNames`・`officialProjectNamesForType`双方で`bt != null`のガードを追加して修正。修正後は`UnsupportedBudgetTypeFormException("(未設定)")`が正しく投げられる。
2. **既存テストの前提陳腐化**: `ExcelExportServiceCycle32Test`の5テストは`budgetTypeId`を設定しない合成Projectを使っており、区分非依存だった旧ロジック（フラットな`Set<String>`）を前提にしていた。区分1を明示するよう更新。
3. **CCクルー観点B指摘（不採用→是正済み）**: 個人雑費(`form26_misc_unsupported`)ガードは従来`preflightCapacity(checkForm26=true)`経由でのみ実行されており、様式2-6を含まない単独の様式2-4出力経路（`ActivityController#exportOne(form=2-4)`、`ExportController#index(exportType=2-4)`、`ExcelExportService#exportForm24`自体）では一度も呼ばれていなかった（Cycle 39以前からの既存の穴）。`preflightMiscCostSupported`として独立メソッドに切り出し、Controller二重防御・Service最終防御の両方に上記3箇所すべてへ追加した。

## 全受入確認（5項目）

1. **区分1（選手強化費）が無影響であること**: `populate24Side`・`pruneTemplateEllipses24Side`・`clearSide24`は無変更。`renderForm24Group`内で区分1グループは従来と同じ`SHEET_24`クローン経路を通ることをコードレビューで確認。既存の選手強化専用回帰テスト（丸16組合せテスト等）は無修正のまま全通過。 → **確認済み**
2. **区分3（ふるさと）「訪問」を含む新規保存の正しさ（性別人数含む）**: `ActivityController.save()`が区分3を許可し事業名をサーバー検証、`populate24SideFurusato`が`target_category`から男女いずれかへ全人数を計上。`ExcelExportServiceCycle39Test`で丸選択・分類ロジックを検証。実データを用いた新規保存→2-4出力のE2E検証はDBシード作業が必要なため今回は実施していない（丸・preflight・writer個々のロジック検証に留まる）。 → **ロジック単位で確認済み、E2E未実施（次点課題）**
3. **区分3の超過費目（使用料賃借料・報償費・旅行雑費・駐車料・個人雑費）が全出力経路（単体/まとめ/年度末/legacy）でDB変更なしに安全停止**: `annualFormExcessCostLabels`区分3分岐に旅行雑費を追加。`preflightAnnualFormCompatibility`は`exportForm24`・`buildCombinedWorkbook`・`buildAnnualClosingWorkbook`全経路で呼び出し済み（既存）。個人雑費は上記の是正により単独2-4出力経路にも追加。 → **確認済み**
4. **区分2（トップチーム）既存活動の2-4出力安全停止、新規POST拒否**: `OFFICIAL_PROJECT_NAMES_BY_TYPE`に区分2のキーがないため`preflightOfficialProjectNames`が必ず`UnsupportedBudgetTypeFormException`を投げる。`renderForm24Group`も区分2グループに対して`idx24Furusato`側テンプレートが選ばれないよう設計上到達しない（到達しても例外を投げる二重防御）。新規保存は`ActivityController.save()`が区分1/3以外を拒否。既存の`save_existingActivity_budgetType2_stillAllowed_serviceCalled`テストは無修正のまま通過。 → **確認済み**
5. **年度末出力で2-2-1/2-4/2-5/2-6/2-7が正しく、印刷範囲の漏れがないこと**: `buildAnnualClosingWorkbook`→`generateActivityFormSheets`が`renderForm24Group`経由で区分別に正しいテンプレートを選択。2-2-1/2-5/2-6/2-7は今回無変更。既存の年度末回帰テスト（`ExcelExportServiceTest`, `ExcelExportServiceCycle32Test`）は全通過。 → **確認済み（既存データにふるさと活動を含む年度末E2Eは未実施）**

## CCクルー結果（3角度、並行実施）

- **観点A（座標・丸・印刷範囲照合）**: **採用**。実測座標6項目・丸6アンカーとも`populate24SideFurusato`/`classifyFurusatoEllipse24`実装値と完全一致を確認。`書類.xlsx`のdrawing2.xml実物とも一致、id衝突なし。
- **観点B（出力経路・安全停止検査）**: 初回**不採用**（個人雑費ガードが単独2-4出力経路で漏れ）→ 是正実施（`preflightMiscCostSupported`独立化・3箇所へ追加）→ 再検証済みで解消。
- **観点C（生成Excel構造検査）**: **採用**。シート名生成・末尾テンプレート削除ループ・cloneSheet重複呼び出し・書類.xlsx内シート名の完全一致を確認。軽微な観察点（`idx24`単独ゲートが将来的に片テンプレート欠落時にふるさと分も無言スキップし得る）を予防的に是正済み（`idx24 != -1 || idx24Furusato != -1`）。

## テスト結果

Docker pilotネットワーク内（`maven:3.9.16-eclipse-temurin-17`、db=pilot MySQL）で`mvn -B test`を実施。

- 1回目: NPE発覚により5+1件失敗（自己検出→即修正）
- 2回目: 既存テストの前提陳腐化により5件失敗（Cycle32Test）→ 即修正
- 3回目（最終）: **151件中151件成功、失敗0・エラー0**（`MVN_EXIT_CODE=0`）

## Docker可否

可（`budget-pilot-net`上の`db`コンテナ稼働中を確認し、上記の通りテスト実施）。

## その他の申し送り

- 受入確認2・5に記載のとおり、新規DBシードを用いた実データE2E（実際の画面操作→保存→Excel出力を人手/自動テストで通す）は未実施。ロジック単体（preflight・丸・writer列位置）は実測値照合とテストで検証済みだが、Kazumaxまたは次サイクルでの実機確認を推奨する。
- 丸の重なり等の目視確認は、Cycle 38 Take2同様に本環境にExcel/LibreOffice等の描画ツールがなく未実施。移植元は実測済み原本のバイト単位コピーであるため座標的な誤りのリスクは低いが、軽い目視確認をKazumaxへ依頼したい。

## commit hash

f9bb8db

## app.version

v1.04
