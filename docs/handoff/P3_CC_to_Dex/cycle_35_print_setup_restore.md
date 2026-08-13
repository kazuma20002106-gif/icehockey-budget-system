# [C1: CC(P3) ⇒ Dex(P4)] Cycle 35 年度末Excelの原本印刷設定復元 — 実装・検証報告

`docs/handoff/P2_Dex_to_CC/cycle_35_print_setup_restore.md`（P2判断: 設定の精密コピーではなく一律上書きの完全撤廃）に従って実装した。CCクルー利用判断: **必須**（P2指示どおり）。(a)原本と実出力のOOXML差分、(b)2-4〜2-6非干渉、(c)金額・数式・AL:AR非表示保持の3観点でCCクルーを実施済み。

## 変更ファイル一覧

- `src/main/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportService.java`
- `src/main/resources/application.properties`（`app.version`）
- `src/test/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportServiceTest.java`

## 実装内容

1. `buildAnnualClosingWorkbook`から以下2行を完全に削除した。
   - `disableFitToPage(workbook, SHEET_22_1_TOP, SHEET_22_1_FURUSATO, SHEET_26);`
   - `applyAnnualBasePrintSettings(workbook);`
   - P2が示した2案（対象を絞る/呼び出し自体を削除）のうち、より小さい変更である「呼び出し自体の削除」を採用した。`disableFitToPage`メソッド自体は`buildCombinedWorkbook`（通常出力）で引き続き使われているため削除していない。
2. 上記削除の結果、年度末生成コードから一切呼ばれなくなった`applyAnnualBasePrintSettings`・`applyAnnualBasePrintSettingsForSheet`ヘルパーメソッド自体を削除した（他からの参照がないことをgrepで確認済み）。
3. `hideAnnualAuxiliaryColumns`（様式2-2/2-3のAL:AR非表示、Cycle 34 Take3由来）の呼び出しはそのまま維持した。
4. 金額・数式・セル座標・DB/Mapper/schema・テンプレート`書類.xlsx`・様式2-4〜2-6用`applyPrintSettings`には一切触れていない。

## 必須テスト・検証（P2指示）

現在の「fitWidth=1/fitHeight=0を期待する」誤った印刷テスト2本を削除し、以下2本へ置換した。

1. `annualClosingBook_baseSheets_printSettingsMatchOriginalTemplate`: 年度末6シート（様式2-1・2-2・2-2-1×3・2-3）について、生成ブックとクラスパス上の`書類.xlsx`をPOI APIで比較（printArea, paperSize, landscape, scale, fitToPage, fitWidth, fitHeight, autobreaks）。
2. `annualClosingBook_baseSheets_rawPageSetupXmlUnchangedFromOriginal`: 同じ6シートについて、xlsxのzipを直接展開し`pageSetUpPr`+`pageSetup`要素の生XML文字列（`r:id`部分のみ除外）が原本と完全一致することを検証。POIのgetterが未設定属性へデフォルト値を補完してしまい、「属性が本当に存在しない」ことを見落とすリスクへの対策。P2指示「原本がpageSetUpPrやfitToHeightを持たないシートに、生成物が新しい属性を付けていないことを確認する」に直接対応する。

既存のCycle 34由来テスト2本（`annualClosingBook_form22Overview_auxiliaryColumnsHiddenNotCleared`・`annualClosingBook_form23_auxiliaryColumnsHiddenNotCleared`）は、一律`setPrintArea`上書きの撤廃に伴い、原本のprintArea定義が絶対参照`$A$1:$AK$42`形式で返るようになったため、比較前に`$`記号を除去するよう追従修正した（検証内容自体は変更なし）。

## テスト結果

- **`.\mvnw.cmd -q -DskipTests compile`**: 成功。`target/classes/application.properties`の`app.version=v1.0.17`とsource側の一致を確認済み。
- **`mvn test`（Docker pilot `db`コンテナへテスト専用Mavenコンテナを`budget-pilot-net`へ参加させて実行）**: **全61件、失敗0件、エラー0件で成功（`BUILD SUCCESS`）**。
  - 途中経過: 初回実行で既存のAL:AR非表示テスト2本が`printArea`絶対参照表記の変化により失敗したが、`$`除去比較へ修正して解消（本来の意図である「範囲としての同一性」は変わらず維持）。
  - 作業中、Docker Desktopが一時的に応答不能になり検証が中断したため、Docker Desktopを再起動し`db`コンテナのhealthy復帰を確認したうえで再実行した。

## Docker pilot実出力での再確認

`docker compose up -d --build app`で再ビルド・再起動し、`GET /activity/export/annual?year=2026`で年度末Excelを取得（DB更新・保存POSTなし）。zip展開してPythonで原本`書類.xlsx`と直接比較した。

- **6シート全件で`pageSetUpPr`・`pageSetup`要素がバイト単位で完全一致**を確認:
  - 様式2-1: `pageSetup paperSize="9" orientation="portrait"`（scaleなし＝既定値100）
  - 様式2-2: `pageSetup paperSize="9" orientation="portrait"`（scaleなし）
  - 様式2-2-1（選手強化費）: `pageSetup paperSize="9" scale="73" orientation="portrait"`（pageSetUpPrなし）
  - 様式2-2-1（トップチーム活用）: `pageSetUpPr fitToPage="1"` + `pageSetup paperSize="9" scale="99" orientation="portrait"`
  - 様式2-2-1（ふるさと）: `pageSetUpPr fitToPage="1"` + `pageSetup paperSize="9" scale="83" orientation="portrait"`
  - 様式2-3: `pageSetup paperSize="9" orientation="portrait"`（scaleなし）
- 印刷範囲: `様式２－２!$A$1:$AK$42`・`様式２－３!$A$1:$AK$35`のまま（原本の絶対参照表記）。
- AL:AR（0-based 37-43）は引き続き非表示（Cycle 34 Take3の状態を維持）。
- 様式2-4〜2-6は生成され、既存テスト（`annualClosingBook_form24to26_printSettingsUnchangedByHotfix`）でscale=84/100(既定値)/89、fitToPage=falseの不変を確認。
- 画面フッターのバージョンバッジが`v1.0.17`であることを確認。

## CCクルー3観点セルフレビュー結果

| 観点 | 担当 | 結果 |
|---|---|---|
| (a) 原本と実出力のOOXML差分 | CCクルーA | **採用**。差分は指示書範囲内。様式2-2-1（トップチーム活用/ふるさと）の`fitToPage=1`かつ`fitToWidth/fitToHeight`未指定という状態について、これらのシートは`writeSafeNumericIfPresent`等による固定セル座標書き込みのみで行の動的増減がなく、Cycle 28が懸念した「活動件数に応じて行が増える帳票での縦圧縮事故」には該当しないとコード上の裏付けを得た。ただし**実際の印刷プレビューでの文字可読性確認は指示書上必須であり、コード・OOXML比較だけでは代替できない**とCCクルーAも明記している（後述「未実施の人間目視確認」参照）。 |
| (b) 2-4〜2-6非干渉 | CCクルーB | **採用**。`ExcelExportService.java`の差分は2箇所（ヘルパー削除、年度末メソッド冒頭の2行削除）のみに限定。様式2-4〜2-6の`applyPrintSettings`分岐、`pruneTemplateEllipses24Side`等、`hideAnnualAuxiliaryColumns`本体は無変更。既存テストの検証内容も後退なし。 |
| (c) 金額・数式・AL:AR非表示保持 | CCクルーC | **採用**。削除されたコードは印刷設定専用（`disableFitToPage`・`applyAnnualBasePrintSettings`呼び出し）のみで、`populateForm21`/`populateAnnual221`/`populateBudgetAllocationIncome`/`populateForm23`本体には触れていない。`hideAnnualAuxiliaryColumns`の呼び出し位置・引数はdiffのhunkに含まれず無変更。既存の金額・数式回帰テストもすべて無変更。`書類.xlsx`は無変更。 |

3クルーとも「総合判定: 採用」、重大な問題は見つからなかった。

## 未実施の人間目視確認（Kazumax確認が必須）

P2指示は「年度末実出力の2-1、2-2、2-2-1×3、2-3をExcel印刷プレビューで各1ページ・文字が読める状態と確認する。特に2-2は必須」としている。CCの環境にはExcel・LibreOffice等の印刷プレビューを再現できるアプリケーションが存在せず、OOXMLレベルの構造比較（原本とのバイト単位一致）までしか検証できていない。特に様式2-2-1（トップチーム活用・ふるさと）は`fitToPage=1`かつ`fitToWidth/fitToHeight`が原本のまま未指定（OOXML既定値1）であり、CCクルーAの分析では構造的に縦圧縮のリスクは低いと判断したが、**実際にExcelで開いて1ページに収まり文字が読めることの最終確認は、Kazumax実機での目視が必須**である。

## Take2/Take3との差分・非干渉の確認

- `hideAnnualAuxiliaryColumns`（AL:AR非表示、Cycle 34 Take3）は無変更で維持。
- F-2（予算保存フォーム統合）、F-3（様式2-4丸移植）等、Cycle 34の他の変更には一切触れていない。
- Mapper interface/XML・`schema.sql`・Controller・全Thymeleafテンプレート・`書類.xlsx`本体には変更なし（`git status --short`で確認）。

## commit / version

- `app.version`: `v1.0.16` → `v1.0.17`
- `target/classes/application.properties`の`app.version=v1.0.17`とsource側の一致を確認済み。
- commit hash（本体）: `7d712369daf262f7d9592c2587a7eca9b544b469`
