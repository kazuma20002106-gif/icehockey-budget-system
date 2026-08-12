# Cycle 33 Hotfix: 様式2-2-1×3の横幅印刷設定 — P3実装・検証報告

[C1: CC(P3) ⇒ Dex(P4)]

`docs/handoff/P2_Dex_to_CC/cycle_33_hotfix_221_print.md` の指示どおり、様式2-2-1×3の印刷設定だけを実装した。Mapper・schema.sql・Controller・保存処理・原本xlsx・金額計算・2-1〜2-3の現行印刷設定・2-4〜2-6のCycle32印刷設定・`/export`のルーティングには一切触れていない。

## 変更ファイル一覧

- `src/main/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportService.java`
- `src/test/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportServiceTest.java`
- `src/main/resources/application.properties`（`app.version`）

## 実装内容

`ExcelExportService#applyAnnualBasePrintSettings` へ、既存3枚（様式2-1/2-2/2-3）に続けて既存定数`SHEET_22`/`SHEET_22_1_TOP`/`SHEET_22_1_FURUSATO`を追加した。新しい集計ヘルパーや条件分岐は作らず、既存の`applyAnnualBasePrintSettingsForSheet`（無変更）をそのまま再利用した。

```java
private void applyAnnualBasePrintSettings(Workbook workbook) {
    applyAnnualBasePrintSettingsForSheet(workbook, SHEET_21, "A1:AN45");
    applyAnnualBasePrintSettingsForSheet(workbook, SHEET_22_OVERVIEW, "A1:AK42");
    applyAnnualBasePrintSettingsForSheet(workbook, SHEET_23, "A1:AK35");
    // Cycle 33 Hotfix: 様式2-2-1×3（選手強化費/トップチーム活用/ふるさと）も同じ横幅1ページ固定を適用する。
    applyAnnualBasePrintSettingsForSheet(workbook, SHEET_22, "A1:AN44");
    applyAnnualBasePrintSettingsForSheet(workbook, SHEET_22_1_TOP, "A1:AN43");
    applyAnnualBasePrintSettingsForSheet(workbook, SHEET_22_1_FURUSATO, "A1:AN43");
}
```

`disableFitToPage(workbook, SHEET_22_1_TOP, SHEET_22_1_FURUSATO, SHEET_26)`の直後に`applyAnnualBasePrintSettings`が呼ばれる既存の順序は変更しておらず、`disableFitToPage`が先に`SHEET_22_1_TOP`/`SHEET_22_1_FURUSATO`を`fitToPage=false`にした後、直後の`applyAnnualBasePrintSettings`が`fitToPage=true`へ確実に上書きする「後勝ち」設計になっている。`SHEET_26`は今回の対象に含めておらず、`disableFitToPage`による`fitToPage=false`のまま維持される。

各シートは`fitHeight=0`（無制限）を明示指定しており、これは前サイクル（通常Cycle 33）で確立した「`setFitHeight`を呼ばないとOOXML既定値1に解釈され、Cycle28で修正した縦圧縮バグを再発させる」という知見をそのまま踏襲している。`setScale`は一切呼んでおらず、2-2-1×3の既存倍率（選手強化費73%・トップチーム99%・ふるさと83%）は変更していない。

## 必須テスト

`ExcelExportServiceTest.java`へ以下を追加した。

1. **`annualClosingBook_form221x3_printSettingsFixWidthOnly`**: 2-2-1×3それぞれについて、印刷範囲（`A1:AN44`/`A1:AN43`/`A1:AN43`）・A4・縦向き・`fitToPage=true`・`fitWidth=1`・`fitHeight=0`・`autobreaks=true`を検証。既存の共有ヘルパー`assertPrintSettingsFixWidthOnly`へ`autobreaks`検証を1行追加し、既存の2-1/2-2/2-3のテスト（`annualClosingBook_form21_22overview_23_printSettingsFixWidthOnly`）にも同じ基準を適用した（緩和ではなく強化）。
2. **`annualClosingBook_form24to26_printSettingsUnchangedByHotfix`**: 実DBデータを使い（テストデータの新規作成はしない、既存データが無い環境ではスキップ）、2-4=84%・2-6=89%かつ両方とも`fitToPage=false`が今回のHotfixで変更されていないことを回帰確認。
3. 既存の`annualClosingBook_2026_writesFiscalYearAndClearsForm23Dummies`・`annualClosingBook_realData_hasNoFormulaErrorsAndPreservesLegitimateValues`（2-2／2-2-1の収入・費目集計テストを含む）は無変更のまま維持した。

## 実装後の検証

1. **`.\mvnw.cmd -q -DskipTests compile`**: 成功。
2. **`mvn test`（Docker pilot `db`コンテナへ、テスト専用Mavenコンテナを`budget-pilot-net`へ参加させてフル実行、認証情報はチャット非表示）**: 全テストクラス・成功（exit code 0、失敗0・エラー0）。`ExcelExportServiceTest`単体でも5件成功（既存2件＋新規2件＋autobreaks強化1件の再検証）。
3. **`target/classes/application.properties`の版番号確認**: `app.version=v1.0.11`とsource側の一致を確認済み。
4. **Docker隔離DBでの年度末Excel実出力確認（GET専用、保存POST・DB書込みなし）**: 既存の稼働中pilotコンテナを`docker compose up -d --build app`で再ビルド・再起動し、`GET /activity/export/annual?year=2026`で実際にダウンロードした年度末Excelの生成XMLを直接パースし、6シート（2-1/2-2/2-2-1×3/2-3）すべてで`fitToWidth="1" fitToHeight="0"`・`sheetPr`の`autoPageBreaks="true" fitToPage="true"`・印刷範囲が指示書の表と完全一致することを確認した。

| シート | 印刷範囲 | pageSetup |
|---|---|---|
| 様式2-1 | A1:AN45 | `fitToWidth="1" fitToHeight="0"` |
| 様式2-2 | A1:AK42 | `fitToWidth="1" fitToHeight="0"` |
| 様式2-2-1（選手強化費） | A1:AN44 | `scale="73" fitToWidth="1" fitToHeight="0"` |
| 様式2-2-1（トップチーム活用） | A1:AN43 | `scale="99" fitToWidth="1" fitToHeight="0"` |
| 様式2-2-1（ふるさと） | A1:AN43 | `scale="83" fitToWidth="1" fitToHeight="0"` |
| 様式2-3 | A1:AK35 | `fitToWidth="1" fitToHeight="0"` |

既存scale（73/99/83%）は変更前後で一致しており、`setScale`を呼んでいない設計どおりであることを確認した。

5. **2-2/2-2-1の数値セル非変更の確認**: `applyAnnualBasePrintSettingsForSheet`は`setPrintArea`・`PrintSetup`関連API・`setAutobreaks`・`setFitToPage`のみで構成され、`setCellValue`・`writeSafeNumeric`・`writeSafe`等の値書込みAPIを一切含まない。`populateAnnual221`・`populateBudgetAllocationIncome`・`populateForm23`（収入・費目集計を担当する既存メソッド）には今回のdiffで一切変更がない。`buildAnnualClosingWorkbook`内で`applyAnnualBasePrintSettings`の呼び出しはこれら値書込みメソッドより前に位置しており、実行後にDocker実出力・既存テストとも数式エラー0件・値の変化なしを確認した。
6. **`git diff --name-only`**: 上記「変更ファイル一覧」の3件のみ（P2「変更してよい範囲」①②③に完全一致、④の本報告書は本コミットで追加）。既存の未追跡handoff・`tmp/`・共通マニュアル差分には触れていない。

## CCクルー3観点セルフレビュー結果（P2指示: 必須）

| 観点 | 担当 | 結果 |
|---|---|---|
| Excel（2-2-1×3の設定と2-1〜2-6の非退行） | CCクルー | **採用**。印刷範囲の正確性、`disableFitToPage`との後勝ち動作、2-4〜2-6非退行、既存ヘルパー本体の無改変、scale不変をすべて確認。 |
| 金額（2-2／2-2-1の収入・費目セル非変更） | CCクルー | **採用**。`applyAnnualBasePrintSettingsForSheet`にセル書込みがないこと、金額計算メソッドの無改変、呼び出し順序、既存テストの無改変、Mapper・schema・原本xlsx無変更をすべて確認。 |
| 回帰（diff範囲、テスト、版番号、Docker DB非更新、未追跡物の非混入） | CCクルー | **採用**（軽微指摘1件、対応済み）。実装内容自体は指示書どおりで妥当と判定。指摘は「レビュー実施時点でP3報告書がまだ作成されていなかった」という作業順序上の指摘のみで、実装上の問題ではない。本報告書の作成をもって解消した。 |

3クルーとも実装内容自体は「採用」。修正が必要な実装上の問題は0件だった。

## Docker DB・host MySQL・原本xlsxを変更していない証拠

- `git status`・`git diff`で`Mapper`・`schema.sql`・`Controller`・原本`書類.xlsx`・Docker設定（`compose.yaml`等）に変更が一切ないことを確認した。
- Docker pilot検証は、既存の稼働中コンテナに対し`docker compose up -d --build app`でアプリだけ再ビルド・再起動し、`GET /activity/export/annual`で読み取り専用のダウンロードのみを行った。保存POST・DBへの新規データ作成・更新・削除は一切行っていない。

## `git status --short`

変更ファイルは上記「変更ファイル一覧」の3件のみ。既存の大量の未追跡handoffファイル群（本Hotfix開始前から存在するもの）には触れていない。

## commit / version

- `app.version`: `v1.0.10` → `v1.0.11`
- `target/classes/application.properties`の`app.version=v1.0.11`とsource側の一致を確認済み。
- commit hash（本体）: `73bc158`
- commit hash（docs）: `d577166`
