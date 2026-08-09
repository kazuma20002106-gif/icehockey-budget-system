# Cycle 28: 年度末Excelの金額整合性・印刷品質 P3実装・検証報告

[C1: CC(P3) ⇒ Dex(P4)]

`docs/handoff/P2_Dex_to_CC/cycle_28_excel_amount_and_print_integrity.md` の指示どおり、Take1→Take2→Take3の順に実装・検証する。本ファイルはTake1完了時点の中間版であり、Take2・Take3完了後に追記して最終版とする。

---

## Take 1 — 印刷品質、残値、図形、全活動出力操作

### 3.1 原本基準表（実装前に実測・確定）

実際にコードから `workbook.cloneSheet()` または `workbook.getSheet()` で使用されているテンプレートシートのみを対象とした（同名だが未使用の旧版・重複シートが原本には多数残っているが、出力時に全て削除されるため対象外）。

| シート | 用紙 | 向き | 印刷範囲 | scale | fitToPage(原本) |
|---|---|---|---|---|---|
| 様式２－１ | A4(9) | 縦 | A1:AN45 | なし | なし |
| 様式２－２ | A4(9) | 縦 | A1:AK42 | なし | なし |
| 様式２－２－１　事業別決算書（選手強化費） | A4(9) | 縦 | A1:AN44 | 73% | なし |
| 様式２－２－１　事業別決算書（トップチーム活用) | A4(9) | 縦 | A1:AN43 | 99% | **あり(fitToPage=1)、fitToWidth/fitToHeight未指定** |
| 様式２－２－１　事業別決算書（ふるさと） | A4(9) | 縦 | A1:AN43 | 83% | **あり、同上** |
| 様式２－３ | A4(9) | 縦 | A1:AK35 | なし | なし |
| 様式２－４①②事業実施・実績報告書（選手強化費） | A4(9) | 縦 | A1:AK47 | 84% | なし |
| 様式２－５①事業別参加者名簿（選手強化） | A4(9) | 縦 | A1:J40 | なし | なし |
| 様式２－６①事業別領収書１（選手強化） | A4(9) | 縦 | A1:AR53 | 89% | **あり、同上** |

**印刷品質の致命的リスクの実測結果**: 上記3シート（2-2-1トップチーム、2-2-1ふるさと、2-6①）は原本のXMLで`<sheetPr><pageSetUpPr fitToPage="1"/></sheetPr>`が設定されているにもかかわらず、`<pageSetup>`要素に`fitToWidth`/`fitToHeight`の明示指定がない。OOXML仕様では両属性とも未指定時は既定値`1`として扱われるため、**実質的に「横1ページ×縦1ページに強制圧縮」＝FitHeight=1と同じ状態**になっていた。内容量に関わらず縦1ページへ押し込まれるため、行数が多い場合に文字が判読不能なレベルまで縮小される致命的リスクがある（Dex Blueprint指摘のバグそのもの）。

### 2-2 削除候補セル（値のみ）

`様式２－２`シートは現行コードで一切書き込みがなく、印刷範囲（A1:AK42）外のAN〜AP列（16〜32行）に原本作成時点の具体的な決算例（14,110円等、実在した過去年度の実データそのもの）が残置されていた。印刷範囲外のため印刷結果には現れないが、Excelを開いて確認する担当者が誤解する恐れ、および「DBと無関係な残存数値」というデータ衛生上の問題があるため、実測確定した以下28セルの**値のみ**をクリアした（数式・スタイル・結合・列幅・印刷範囲は一切変更しない）。

`AN16,AP16 / AN17,AP17 / AN18,AP18 / AN19,AP19 / AN20,AP20 / AN21,AP21 / AN22,AO22,AP22 / AN23,AO23,AP23 / AN24,AP24 / AN28,AP28 / AN30,AP30 / AN31,AP31 / AN32,AP32`

なお、印刷範囲内にある `J7`（補助金）・`J8`（負担金）にも原本の具体的な数値（2,625,000円／15,309円）が残っているが、これらはTake2・Take3で実データに基づく計算値へ**置き換える**対象であるため、Take1では意図的に触れていない（クリアだけして空欄にすると、Take2/3投入までの間だけ0円扱いになってしまうため）。

### 2-4 削除候補図形（保留・要確認）

様式2-4テンプレート（drawing1.xml）を実測したところ、楕円図形12個のうち4個（列AM/AN=座標38付近、行11〜17）が、既存の`pruneTemplateEllipses24Side`の判定範囲（列4〜17／21〜34）に一切含まれず、**常に無条件で残存する**ことを確認した。ただし、これらは全て印刷範囲（A1:AK47、列0〜36）の**外側**にあり、印刷結果には一切現れない（Excelで横スクロールしないと見えない）。

P2指示は「削除対象が別の手作業用楕円であることを確認してから、その1個だけを削除する」だが、実測では該当候補が8個（AL/AM列、行11〜17に集中）見つかり、「1個」という記述と一致しない。印刷結果に影響しないローリスクな残留物ではあるが、**推測でどれか1個だけを選んで削除することは行わなかった**（PROJECT_RULES「推測による...図形全削除は禁止」に従う）。Dex(P4)での追加確認をお願いしたい。詳細座標は本報告末尾の付録を参照。

### 3.2 印刷設定の是正（実装）

`ExcelExportService`に`disableFitToPage(Workbook, String... sheetNames)`ヘルパーを追加し、上記3シート（2-2-1トップチーム／ふるさと／2-6①）が使われる全ワークブック構築経路（`buildAnnualClosingWorkbook`・`buildCombinedWorkbook`・`exportMultiSheet`）の直後で呼び出し、`fitToPage`を明示的に`false`へ設定した。既存のscale%（99/83/89）は一切変更していない。対象外のシートには何もしない（一律適用ではなく、実測で確認した3シートのみに限定）。

### 3.3 残値・図形クリア（実装）

- 上記「2-2削除候補セル」28箇所を`clearCell`（値のみ空欄化）で処理。
- 2-4図形は上記のとおり、確証が持てなかったため**削除を保留**した。既存の`pruneTemplateEllipses24Side`（活動名・対象区分の選択丸ロジック）はそのまま変更していない。

### 3.4 年度の全活動出力

`ExportController`の`/export/year/preview`・`/export/year/download`に、既定値`"filtered"`の`scope`パラメータを追加した。

- `scope`省略時（既定）: 従来どおり`budgetTypeId`・`month`・`targetCategory`・`projectName`を維持した`findFiltered`呼び出し。既存の動作・URLへの後方互換を完全に保持。
- `scope=all_year`: `findFiltered(year, null, null, null, null, null)`を呼び、年度以外の4条件をすべて無視する。印刷状態は元々どちらの経路もnull（対象外）のため変更なし。

画面側（`year_setup.html`）に、通常の「プレビューへ進む」ボタンとは別に「現在の絞り込みを無視し、年度の全活動を出力する」ボタンを追加し、クリック時にSwal確認ダイアログを表示してから`scope=all_year`で送信する。`year_preview.html`には`scope=all_year`の場合だけ警告アラートを表示し、ダウンロードフォームにも`scope`を引き継ぐhidden fieldを追加した。

### Take1 受入確認（Docker pilot実機）

1. **既存動作の後方互換**: `budgetTypeId=1`で絞り込んだ通常プレビューは、対象2事業（同区分の活動のみ）を正しく表示。
2. **新規全活動操作**: 同じ絞り込み条件下で「年度の全活動を出力する」を実行すると、対象が3事業（区分を問わず年度内全件）に増え、画面上に警告文言が明示されることを確認。
3. **印刷設定**: ダウンロードした実際のExcelをPythonで構造検証し、2-2-1トップチーム／ふるさと／2-6①（およびそのクローン全て）で`fitToPage=False`、scale値は原本のまま（99/83、2-6はscale未指定=100%）であることを確認。
4. **残値クリア**: 同ファイルの様式２－２ AN16/AP16/AN22/AO22/AP22/AN32/AP32が全て空欄（None）になっていることを確認。J7/J8は意図どおり未変更（2,625,000／15,309のまま）。

### compile / test

- `.\mvnw.cmd -q -DskipTests compile`: 成功。
- `mvnw.cmd test`: 全件成功（exit code 0）。DB接続はDocker pilotの`db`コンテナへ、テスト用Mavenコンテナを`budget-pilot-net`へ参加させて実行（ホストDB非接続、認証情報はチャット非表示）。

### Take1 差分ファイル

- `src/main/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportService.java`
- `src/main/java/com/miyazaki/icehockey/budgetsystem/controller/ExportController.java`
- `src/main/resources/templates/export/year_setup.html`
- `src/main/resources/templates/export/year_preview.html`

`ExcelExportService.populate24Side`・`pruneTemplateEllipses24Side`本体・金額計算ロジック・mapper・schema・Controller URLは変更していない。

---

---

## Take 2 — 補助金と様式2-3

### 4.1 金額定義（実装）

原本を実測したところ、様式２－２のJ7（2,625,000円）、様式２－２－１選手強化費のJ7（1,871,541円）、トップチームのJ7（0円）、ふるさとのJ7（605,000円）は、いずれも過去の具体的な決算例がそのまま値として残置されていた（現行コードは元々これらのセルへ一切書き込んでいなかった）。

`ExcelExportService`に`populateBudgetAllocationIncome(Workbook, int fiscalYear)`を追加し、`budgetAllocationMapper.findByFiscalYear(fiscalYear)`の結果を集計して以下へ書き込む。

- 様式２－２ J7 = 当該年度の全`budget_allocations.allocated_amount`の合計
- 様式２－２－１選手強化費 J7 = budgetTypeId=1の合計
- 様式２－２－１トップチーム J7 = budgetTypeId=2の合計
- 様式２－２－１ふるさと J7 = budgetTypeId=3の合計（未登録の場合は0を明示的に上書き）

既存の支出費目セル・数式・2-2と2-2-1の支出合計照合ロジックは一切変更していない。

### 4.2 様式2-3（実装）

上部（1〜23行）を実測したところ、`B17/K17/T17/AC17/AM17/AO17/AM18/AO18`の8セルに、「例）」で始まらない実データ（種別="選手強化"、内示額2,020,000円、移動額145,239円、移動先="ふるさと選手"等）が残置されていることを確認した。`populateForm23`にこの8セルのみを対象とした`clearCell`呼び出しを追加した。

- `B13/K13/T13/AC13`（"例）少年男子"）、`B21/K21/T21/AC21`（"例）①選手強化費"）はいずれも原本の記入案内である例示行のため、一切変更していない。
- `AM19`（`=SUM(AM17:AM18)`）・`AO19`（`=AO18-AO17`）の集計式はそのまま残し、削除していない（参照元セルが空になるため自然に0扱いになる）。
- ラベル・罫線・書式・結合・下部「補助額変更後」表の既存処理は無変更。

トップチームは原本に非例示行が存在しないため、Take1同様に書き込み対象外のまま。

### Take2 受入確認（Docker pilot実機）

予算管理画面から2026年度・選手強化費・成年女子へ内示額1,234,000円を登録し、年度末ファイル（全活動操作）をダウンロードして構造検証した。

| 項目 | 結果 |
|---|---|
| 様式２－２ J7 | 1,234,000（登録した内示額の合計と一致） |
| 様式２－２－１選手強化費 J7 | 1,234,000（区分一致） |
| 様式２－２－１トップチーム J7 | 0（未登録区分は0） |
| 様式２－２－１ふるさと J7 | 0（同上） |
| 様式２－２ J10（収入合計、数式評価値） | 1,249,309（=J7 1,234,000 + J8 15,309※Take3未対応分。数式が新J7を正しく反映） |
| 様式２－３ B17/K17/T17/AC17/AM17/AO17/AM18/AO18 | 全てNone（クリア成功） |
| 様式２－３ B13/K13/T13/AC13、B21/K21（例示行） | 変更なし（保持） |
| 様式２－３ AM19/AO19（集計式） | 数式のまま保持 |
| 支出合計照合（既存ロジック） | 対象活動に支出0円のため0=0で一致、既存ロジックは無変更につき回帰なし |

検証後、登録した内示額は0へ戻して原状復帰済み。

### compile / test

- `.\mvnw.cmd -q -DskipTests compile`: 成功。
- `mvnw.cmd test`: 全件成功（exit code 0）。Take1と同じ方式（Docker pilot db、認証情報非表示）。

### Take2 差分ファイル

- `src/main/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportService.java`（追記）

Controller・Mapper・schema・テンプレートは変更していない。

---

## 付録: 2-4テンプレート図形の実測データ（Dex確認用）

様式２－４①②（drawing1.xml）の全12楕円のうち、`classifyTemplateEllipse24`の判定範囲外（列4〜17／21〜34の外）にあり常に残存する8個:

| 列(0idx) | 行(0idx, Excel行では+1) | 備考 |
|---|---|---|
| 38 | 10 (Excel11) | 印刷範囲外(列36まで) |
| 38 | 12 (Excel13) | 同上 |
| 38 | 14 (Excel15) | 同上 |
| 38 | 16 (Excel17) | 同上 |
| 38 | 10 (Excel11) | 重複座標2個目 |
| 38 | 12 (Excel13) | 同上 |
| 38 | 14 (Excel15) | 同上 |
| 37 | 15 (Excel16) | 同上 |

（Take2・Take3は追って本ファイルへ追記）
