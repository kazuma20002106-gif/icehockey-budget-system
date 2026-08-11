# Cycle 32: Excel 印刷設定・収容上限 — P3実装・検証報告

[C1: CC(P3) ⇒ Dex(P4)]

`docs/handoff/P2_Dex_to_CC/cycle_32_excel_print_capacity.md` の指示どおり実装した。原本xlsx・DB・Mapper・保存処理には一切触れていない。編集対象は指示どおり`ExcelExportService.java`と、出力前に安全に停止するための既存Controller・既存テンプレートのみ。

## 変更ファイル一覧

- `src/main/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportService.java`
- `src/main/java/com/miyazaki/icehockey/budgetsystem/controller/ActivityController.java`
- `src/main/java/com/miyazaki/icehockey/budgetsystem/controller/ExportController.java`
- `src/main/resources/templates/activity/list.html`
- `src/main/resources/templates/export/index.html`
- `src/main/resources/templates/export/preview.html`（`/export/download`が絞り込み条件を受け取れるようhidden field 6個を追加）
- `src/main/resources/templates/export/year_setup.html`
- `src/main/resources/application.properties`（`app.version`）
- 新規テスト3本（下記「必須テスト・検証」参照）

## 1. 印刷設定は cloneSheet の直後に共通ヘルパーで復元

`applyPrintSettings(Sheet sheet, PrintForm form)` を新設し、`workbook.setPrintArea()`・`PrintSetup.setPaperSize(A4)`・`setLandscape(false)`・`setScale()`・`sheet.setFitToPage(false)` を、以下**全9箇所**のclone直後・値や図形の操作前に呼び出した。

- `exportForm24`（単独出力・複数出力の2箇所）
- `exportMultiSheet`（2-5/2-6共通、prefix連動でPrintForm.FORM_25/FORM_26を切替）
- `buildCombinedWorkbook`（2-4/2-5/2-6の3箇所）
- `generateActivityFormSheets`（2-4/2-5/2-6の3箇所、年度末出力で使用）

倍率・fitToPage・印刷範囲は指示表のとおり実装した（2-5には倍率を追加していない）。Docker pilot実機で年度末決算ファイルを実際にダウンロードし、生成された`2-4_`/`2-5_`/`2-6_`シートのXML（`pageSetup`・`sheetPr`・`_xlnm.Print_Area`）を直接検査し、以下を確認した。

| 様式 | pageSetup | fitToPage | Print_Area |
|---|---|---|---|
| 2-4 | `paperSize="9" orientation="portrait" scale="84"` | `false` | `A1:AK47` |
| 2-5 | `paperSize="9" orientation="portrait"`（倍率なし） | `false` | `A1:J40` |
| 2-6 | `paperSize="9" orientation="portrait" scale="89"` | `false` | `A1:AR53` |

## 2. 2-4 の不要な楕円は「完全一致する範囲」だけ削除

新規メソッド`pruneStrayEllipses24(Sheet sheet)`を追加し、対象を**楕円(ellipse)図形に限り**、`from.col`が37〜39（AL〜AN）かつ`from.row`が10〜17（Excel 11〜18行）のものだけ削除するようにした。既存の`pruneTemplateEllipses24Side`（活動名・対象区分の選択丸、col 4〜17／21〜34、印刷範囲内）とは列範囲が完全に排他的で、二重削除・誤削除は起きない（CCクルーAで確認済み）。

想定を超えて（8個超）削除されそうになった場合は`IllegalStateException`を投げて出力そのものを止める。呼び出しは2-4シート1枚につき、左右両側の`populate24Side`/`pruneTemplateEllipses24Side`が完了した直後に1回だけ行う。

Docker pilot実機で実際に生成した`2-4_`シートのdrawing XMLを検査し、col37-39・row10-17範囲に楕円が**0個**残っていることを確認した（原本テンプレート直読みでのベースライン数は1〜8個の範囲内であることをユニットテストで固定）。

## 3. 人数上限は「出力を始める前」に安全停止

`ExcelExportService`に、DB更新・テンプレート更新を行わないpublic read-onlyメソッド`preflightCapacity(List<Integer> projectIds, boolean checkForm25, boolean checkForm26)`を追加した。

- 2-5: 全参加者が28名以下（超過時 `form25_capacity`）
- 2-6: 交通費・宿泊費・個人雑費の合計が1円以上ある参加者が10名以下（超過時 `form26_capacity`、個人雑費のみの参加者も対象に含む）
- 両方要求時に超過した場合は `form_capacity`
- 検査対象のいずれか1件でも超過があれば直ちに`ExcelCapacityExceededException`（固定コードのみ、活動名・参加者名は含まない）を投げ、それ以降は処理しない
- 11人目・29人目を静かに切り捨てない（例外で必ず止める）

**検査と実出力の数え方が一致するよう共通化**した。`populate26`の有効参加者判定（旧: `tCost+aCost+mCost>0`のインライン式）を、`preflightCapacity`と共有する`hasAnyCost(ProjectParticipant p)`private helperへ置き換えた（判定式・挙動は完全に同一）。

**service側の防御**として、以下の実出力側にも同じ検査を組み込んだ（Controller以外から呼ばれても不正帳票を生成しない）。

- `exportForm25`（`preflightCapacity(ids, true, false)`）
- `exportForm26`（`preflightCapacity(ids, false, true)`）
- `buildCombinedWorkbook`（idx25/idx26の有無に応じて動的に検査）
- `buildAnnualClosingWorkbook`（同上、`generateActivityFormSheets`呼び出し前）

## 4. HTTP 500/空レスポンスにしない導線

`IllegalArgumentException`をControllerまで投げず、各Controllerは**response.setContentType/getOutputStream()を呼ぶ前**にpreflightし、上限超過時は元の画面へ`redirect`する設計にした。

| 経路 | 検査対象 | 失敗時 | 保持した条件 |
|---|---|---|---|
| `POST /export/download` | exportTypeが2-5/2-6/all(既定)のときだけ | `/export`（既存6条件） | year/budgetTypeId/month/targetCategory/projectName/printedStatus |
| `POST /export/year/preview` | 常に両方 | `/export/year/setup` | 絞り込み4条件＋提出情報6項目 |
| `POST /export/year/download` | 常に両方 | 同上 | 同上 |
| `GET /activity/export/year` | 常に両方 | `/activity` | 既存フィルタ |
| `GET /activity/export/annual` | 常に両方 | `/activity` | 既存フィルタ |
| `GET /activity/{id}/export?form=` | formが2-5/2-6/all(既定)のときだけ | `/activity` | なし（元々フィルタ非対応の経路） |

`/export/download`は元々絞り込み条件を受け取っていなかったため、新規に`year/budgetTypeId/month/targetCategory/projectName/printedStatus`の`@RequestParam`を追加し、`export/preview.html`のダウンロードフォームへも対応するhidden field 6個を追加して配線した。`/export/year/*`は既存の`noDataRedirectUrl`を`setupRedirectUrl(..., errorCode)`として汎用化し、`no_data`とcapacity系エラーコードの両方で使い回している。

固定エラーコード（`form25_capacity`/`form26_capacity`/`form_capacity`）に対応するアラートを`activity/list.html`・`export/index.html`・`export/year_setup.html`へ追加した。URLへ例外本文・事業名・人数・個人情報は一切載せていない。

## 5. 宿泊費の内訳表示ガード

`populate24Side`の宿泊費内訳（単価・人数・泊数）ロジックを、以下のとおり修正した。

```java
int accDenom = accommodatedCount * accNights;
if (accDenom > 0 && accommodationSum % accDenom == 0) {
    writeSafeNumeric(sheet, 21, rateCol,  accommodationSum / accDenom);
    writeSafeNumeric(sheet, 21, countCol, accommodatedCount);
    writeSafeNumeric(sheet, 21, daysCol,  accNights);
} else {
    clearCell(sheet, 21, rateCol);
    clearCell(sheet, 21, countCol);
    clearCell(sheet, 21, daysCol);
}
```

人数×泊数が0、または宿泊費合計が人数×泊数で割り切れないときは単価・人数・泊数の3セルを空欄にし、宿泊費合計セル（同じ行の別列）は常に元の正しい合計のまま変更しない。丸め・四捨五入・端数補正は実装していない。総額・交通費・他費目の金額計算式（`total`計算含む）には一切触れていない（CCクルーCで確認済み）。

## 必須テスト・検証

テスト用にDocker pilot DBへ参加者・費用は一切作成していない。境界値テストはすべてMockitoモックによるunit testで実施した（P2指示どおり）。

1. **`.\mvnw.cmd -q -DskipTests compile`**: 成功。
2. **`mvn test`（Docker pilot `db`コンテナへ、テスト専用Mavenコンテナを`budget-pilot-net`へ参加させて実行、認証情報はチャット非表示）**: 全9テストクラス・成功（exit code 0、失敗0・エラー0）。既存の`ExcelExportServiceTest`（実DB読み取りのみ）を含め全件成功。
3. **印刷設定の検証**: 新規`ExcelExportServiceCycle32Test#exportForm24_printSettingsAreRestoredAfterClone`で2-4の`Print_Area`/`A4`/縦/`scale=84`/`fitToPage=false`をPOIで検査。Docker pilot実機の年度末決算ファイル実出力でも2-4/2-5/2-6すべてのXMLを直接検査し、上記「1.」の表のとおり一致を確認。2-5に倍率を追加していないことも確認。
4. **図形削除の検証**: 新規`exportForm24_strayEllipsesOutsidePrintAreaAreRemoved`で、原本テンプレート直読みのベースライン数（1〜8個）と、出力後の残存数（0個）を検査。Docker pilot実機出力でも同範囲の楕円が0個であることを確認。
5. **境界値の検証**: 新規`ExcelExportServiceCycle32Test`で、2-5の28/29名、2-6の費用あり10/11名（個人雑費のみの参加者を含む）、両方要求時の`form_capacity`コードをMockitoモックで検査。各経路のpreflightとservice防御の両方が対象。
6. **Controller導線の検証**: 新規`ActivityControllerExportCapacityTest`・`ExportControllerCapacityTest`（`@WebMvcTest`、DB接続なし）で、通常・年度末preview/download・legacy `/activity/export/year`と`/activity/export/annual`が上限超過時に**500ではなくredirectと固定alert**になること、通常出力の6条件・年度末の絞り込み4条件＋提出情報6項目が往復保持されることを確認。capacity対象外の経路（2-2/2-4指定時）でpreflightCapacityが呼ばれないことも`verify(never())`で確認。
7. **宿泊費内訳の検証**: 新規`exportForm24_accommodationDivisibleEvenly_showsBreakdown`（9,000÷(3人×1泊)=3,000で内訳表示）・`exportForm24_accommodationNotDivisible_blanksBreakdownButKeepsTotal`（10,001÷(3人×1泊)で内訳3セル空欄・合計10,001のまま）を検査。
8. **P3クルー必須（3観点セルフレビュー）**: 下記参照。

## CCクルー補助レビュー結果

P2指示「7. P3クルー必須」に基づき、以下3観点でCCクルー（サブエージェント）による独立セルフレビューを実施した。いずれも実装は行わずレビューのみを担当させ、最終的な採用判断はCC本体が行った。

| 観点 | 担当 | 結果 |
|---|---|---|
| (a) OOXML/印刷・図形範囲 | CCクルーA | **採用**。clone直後の呼び出し漏れなし、印刷設定値は仕様と完全一致、削除範囲の重複リスクなし、8個超過時の安全停止も確認。軽微な観察1件（`applyPrintSettings`が`Workbook`を`Sheet`から逆引きしている点、動作上の問題なし）は修正不要と判断し不採用（コメントのみの指摘のため）。 |
| (b) 境界・全URL・エラー導線 | CCクルーB | **採用**。6経路すべてで出力ストリームを開く前の安全停止を確認、リダイレクト先の条件保持も配線一致、個人情報の非露出も確認。指摘なし。 |
| (c) 金額・丸め・非干渉 | CCクルーC | **採用**。宿泊費内訳ガードが他の金額計算・「計」欄・`hasAnyCost`置き換えに一切影響していないことを確認。軽微な観察1件（`accommodationNights`のDB入力値バリデーションは今回の変更範囲外という指摘）は既存の別領域の話であり本サイクルでの対応不要と判断。 |

3クルーとも「総合判定: 採用」で、修正が必要な指摘は0件だった。

## 実DB・host MySQL・原本xlsxを変更していない証拠

- テストはすべてMockito unit test（DB接続なし）または既存の実DB読み取り専用テスト（`ExcelExportServiceTest`、更新SQL発行なし）。
- Docker pilot実機検証は、既存の稼働中pilotコンテナ（`budget-system-app-1`／`budget-system-db-1`）に対し`docker compose up -d --build app`でアプリだけ再ビルド・再起動し、既存データ（活動1件）に対する**読み取り専用のダウンロード**のみを行った。新規データの作成・更新・削除は一切行っていない。
- `src/main/resources/excel/`（原本テンプレート）・`schema.sql`・`mapper/*.xml`・保存系Serviceへの変更は0件。

## commit / version

- `app.version`: `v1.0.7` → `v1.0.8`
- `target/classes/application.properties`の`app.version=v1.0.8`とsource側の一致を確認済み。
- commit は本体（Java/テンプレート/テスト）とdocsを分けて実施する。commit hashは本報告書のP4起動文に明記する。

## 未確認事項

- 生成Excelの構造検査（POI/XML直読み）はDex(P4)側でも再実施予定（P2記載どおり）。実際の印刷プレビューでのA4 1ページ確認はP4 OK後にKazumax様が行う想定（上限超過の実データ投入テストは不要、P2記載どおり）。
