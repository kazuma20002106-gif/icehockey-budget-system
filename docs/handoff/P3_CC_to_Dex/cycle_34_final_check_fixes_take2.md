# [C1: CC(P3) ⇒ Dex(P4) Take2] Cycle 34 最終チェック指摘の一括修正 — Take2実装・検証報告

`docs/handoff/P4_Rollback/cycle_34_final_check_fixes.md`（NG-1: 実データ依存テスト、NG-2: 様式2-4右側網羅不足）の指示どおり、テストのみを修正した。実装ソース（`BudgetAllocationController.java`・`BudgetSaveService.java`・`ExcelExportService.java`）・Excelテンプレート・DB・Docker設定・UI文言には一切触れていない。

## 変更ファイル一覧

- `src/test/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportServiceTest.java`
- `src/main/resources/application.properties`（`app.version`）

## NG-1: 年度末Excelの既存テストの実データ依存を解消

- `annualClosingBook_2026_writesFiscalYearAndClearsForm23Dummies` を `annualClosingBook_isolatedYear_writesFiscalYearAndClearsForm23Dummies` に改名し、実運用年度`2026`から他年度・実データと衝突しない隔離年度 `9099`（`ISOLATED_FISCAL_YEAR`定数）へ変更した。
- 令和表記の期待値（旧: `8.0`固定）は `year - 2018` から動的に計算するよう変更（`expectedReiwa`）。
- 様式2-3のRow25〜28・Row33の空/0検証ロジック自体は変更せず、対象年度だけを差し替えた。隔離年度には`budget_allocations`等の実データが存在しないため、他年度の入力状況に左右されなくなった。
- `exportAnnualClosingBook(year, Collections.emptyList(), out)` の読み取り専用出力という設計は維持し、DBへの追加・更新・削除は行っていない。

## NG-2: 様式2-4右側選択面の全組合せテストを追加

- `form24Template_allNameCategoryCombinations_selectExactlyOneEllipsePerSelectedSide` を、左面(`colOffset=0`)固定だった旧版から、左右両面(`colOffset=0`と`17`)をループする構成へ拡張した。
- 活動名2種×種別4種×左右2面＝**16ケース**を自動検証。各ケースで、選択面は丸ちょうど2個（活動名1・種別1で`classifyTemplateEllipse24`の6分類いずれかに一致）、反対面は0個、印刷範囲外(stray範囲)は0個であることを確認する。
- `ExcelExportService`の丸削除ロジック（`pruneTemplateEllipses24Side`・`pruneStrayEllipses24`・`classifyTemplateEllipse24`）、`書類.xlsx`、`費用書類.xlsx`は今回一切変更していない（`git diff`でJavaソース側に差分がないことを確認済み）。

## 必須テスト・検証（P4指示5条件）

| 受入確認項目 | 結果 |
|---|---|
| 1. 当該テスト単独が、2026年度の内示額有無に関わらず同じ結果で成功する | 対応済み（隔離年度9099を使用するため2026年度の実データ有無と無関係） |
| 2. `mvnw.cmd test` が全件成功（失敗0件） | 対応済み（下記参照、59件全成功） |
| 3. 2026年度を使う既存の実データテストは、読み取りのみでDB更新しないことを維持 | 対応済み（`annualClosingBook_form24to26_printSettingsUnchangedByHotfix`等の既存テストは無変更） |
| （NG-2）左右×8組合せの16ケースを自動テスト | 対応済み |
| （NG-2）2-4のA4縦・84%・fitToPage=falseと印刷範囲外楕円0件の既存確認が維持 | 対応済み（既存の`annualClosingBook_form24to26_printSettingsUnchangedByHotfix`は無変更のまま） |
| （NG-2）既存の2-2/2-2-1/2-3、2-5、2-6の印刷・金額テストへ差分が及ばない | 対応済み（他テストメソッドは無変更） |

### テスト結果

- **`.\mvnw.cmd -q -DskipTests compile`**: 成功。`target/classes/application.properties`の`app.version=v1.0.15`とsource側の一致を確認済み。
- **`mvn test`（Docker pilot `db`コンテナへテスト専用Mavenコンテナを`budget-pilot-net`へ参加させて実行）**: **全59件、失敗0件、エラー0件で成功（`BUILD SUCCESS`）**。Take1で唯一失敗していた`ExcelExportServiceTest`（実データ依存）も、隔離年度への変更後は8/8件成功。`ExcelExportServiceCycle32Test`（15件）を含む他の全テストクラスも成功のまま。
- **Docker pilot実出力での再照合**（`docker compose up -d --build app`で再ビルド・再起動、`GET /activity/export/annual?year=2026`で年度末Excelを再取得。DB更新・保存POSTなし）:
  - 様式2-4シート「2-4_選手強化費_成年女子_①」のdrawingにellipseが2個のみ、実プロジェクト（強化練習・成年女子）に対応する`PROJECT:強化練習`・`CATEGORY:成年女子`の2分類と一致（Take1と同一結果）。
  - 様式2-2（`sheet2.xml`）の`<cols>`定義で、AM(39)/AN(40)/AO(41)/AP(42)（OOXML 1-indexed。0-based 38-41）が`hidden="true"`、AL(38)・AQ(43+)は非表示なし（Take1と同一結果）。
  - 画面フッターのバージョンバッジが`v1.0.15`であることを確認。

## Take2で変更していないことの確認

- `git status --short`で、今回のcommit対象は`src/test/.../ExcelExportServiceTest.java`と`src/main/resources/application.properties`の2件のみであることを確認。
- `BudgetAllocationController.java`・`BudgetSaveService.java`・`ExcelExportService.java`（本体）・全テンプレートHTML・`書類.xlsx`・`DOCKER_QUICKSTART.md`には今回一切変更していない（Take1のcommit `e8b69e4`・`c93ee12`から差分なし）。
- Mapper interface/XML・`schema.sql`にも変更なし。
- Docker pilot DBへの書込みテストは発生していない（`exportAnnualClosingBook`は読み取り専用パスのまま）。

## commit / version

- `app.version`: `v1.0.14` → `v1.0.15`
- `target/classes/application.properties`の`app.version=v1.0.15`とsource側の一致を確認済み。
- commit hash（本体）: `38ed1bb6c6a26e5941769e391b98a860c218a16d`
