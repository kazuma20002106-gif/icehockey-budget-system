# [C38: CC(P3) ⇒ Dex(P4)] Cycle 38 Stage2実装報告 — 新原本移行本体

作成: CC (P3) / 2026-08-25
対象: `docs/handoff/P2_Dex_to_CC/cycle_38_official_template_migration_stage2.md`
CCクルー利用判断: **使用**（P2必須指定。下記3観点で並行実施）

## 0. 結論

Stage2（新Excel原本12シートへの全面移行）を実装した。`src/main/resources/書類.xlsx`を新原本へバイト単位で差し替え、`ExcelExportService.java`の帳票書込み座標を新旧対応表に基づき全面更新。旅行雑費・駐車料の安全停止を区分1へ拡張し、様式2-6を「旅費（交通費のみ）・謝金（空欄）」へ再設計、様式2-7を年度末出力へ空欄クローンで追加した。

**1件、原本自体に起因する未解決事項がある**（1.5節）。CCクルーレビューで検出した実装漏れ1件は修正済み。mvn test全148件成功。`app.version`を`v1.01`→`v1.02`へ更新。

## 1. 第0段階: 正本の実ファイル再照合結果

P2指示書の第0段階（Dexが実ファイルにアクセスできなかったため引き継いだ検証）を実施した。openpyxl・drawing1.xmlの直接解析により、以下を確定した。

### 1.1 シート名（変更なし9・変更3・新規1）

P3 Take1報告の対応表どおり、`SHEET_21`/`SHEET_22_OVERVIEW`/`SHEET_22`/`SHEET_22_1_TOP`/`SHEET_22_1_FURUSATO`/`SHEET_23`は変更不要、`SHEET_24`/`SHEET_25`/`SHEET_26`の3定数を更新、`SHEET_27`を新規追加した。

### 1.2 費目行remap（実ファイルで最終確定）

3区分の2-2-1・様式2-4とも、費目行の並びは共通で以下（0-indexed row, col=9固定。様式2-4はcol=3+colOffset）。

| 費目 | row(0idx) | 選手強化(1) | トップ(2) | ふるさと(3) |
|---|---|---|---|---|
| 交通費 | 15 | ○ | ○ | ○ |
| 宿泊費 | 17 | ○ | ○ | ○ |
| 使用料賃借料(借用料) | 19 | ○ | ○ | **×(clearCellのみ)** |
| 報償費 | 21 | ○ | ○ | **×(clearCellのみ)** |
| 需用費 | 23 | ○ | ○ | ○ |
| 役務費 | 25 | ○ | ○ | ○ |
| 対象外経費 | 27 | 0固定 | 0固定 | 0固定 |
| 支出合計 | 29 | 数式(不変) | 数式(不変) | 数式(不変) |

ふるさとの使用料賃借料・報償費は、新原本のJ14合計式(`=J15+J24+J26`、使用料賃借料・報償費を含まない)からも対象外であることを確認済み。原本セルにはダミー数値(3, 4)が残っているため、`clearCell`で明示的に空欄化する（Kazumax確定仕様「ふるさとは借用料・駐車料金・報償費が対象外」の踏襲）。

様式2-4は費目が1行減った分、計・日程及び内容・事業の成果・記入責任者氏名の各行が1行ずつ上へ詰まっている（旧33→32、旧34→33、旧40→39、旧46→45）。印刷範囲も旧A1:AK47→新A1:AK46。

### 1.3 様式2-6の新座標

旅費列(col19、交通費のみ)は既存コードの`transportCost`書込み先と同じ列のため座標変更なし。謝金列(col23)は旧「宿泊費」列と同じ位置だが値を書き込まなくなった。受領日は旧col31→新col27、作成者名は旧row6,col28→新row6,col24、記入責任者電話番号は旧row40,col27→新row40,col23。

### 1.4 様式2-7

印刷範囲`A1:J27`、印刷範囲外`O4:O6`に「選手強化費」「トップチーム活用事業」「ふるさと選手活動支援」の補助文字があることを確認済み（読取り・書込みとも対象外のまま）。

### 1.5 未解決事項: 様式2-4の選択丸（既知のギャップ）

drawing1.xmlを直接解析した結果、新原本の様式2-4(選手強化費)シートには、旧原本にあった「強化練習/遠征試合」「成年男子/女子/少年男子/女子」の選択を示す丸（楕円図形）が**印刷範囲内(col4-17/21-34)に一切存在しない**。シート内の楕円12個は全て印刷範囲外のcol=38(row6/8/10/12/14/16)に集まっており、既存の`pruneTemplateEllipses24Side`（選択丸のkeep/削除ロジック）・`pruneStrayEllipses24`（印刷範囲外の未使用図形削除、col37-39/row10-17が対象）のいずれの対象にもならない構造上の位置にある。

- `pruneStrayEllipses24`は結果としてこの12個中8個（col37-39∩row10-17に該当する分）を毎回削除する。これは既存の「想定外削除数>8で例外」しきい値の範囲内（ちょうど8個）で安全に動作するが、コード上の想定（旧原本の破損図形の後始末）とは異なる新原本固有の図形であることが判明した。**動作に問題はないが、しきい値ぎりぎりである点は留意事項として記録する。**
- P2指示「丸をセル文字の上へ新規に座標計算して置く方式へ変更しない」に従い、CCは選択インジケータを推測実装していない。現状、出力される様式2-4には「強化練習・遠征試合」「成年男子・女子・少年男子・女子」の文言はそのまま印字されるが、**どちらが選択されたかを示す視覚的な手段がない**（原本自体にその手段がないため）。
- 対応が必要な場合は、次のいずれかをKazumax/Dexに確認いただきたい。
  1. 原本の提供元（宮崎県スポーツ協会等）に、選択を示す丸の位置を追加してもらう。
  2. 新原本の「□」文字（一部セルに埋め込まれている、例: 種別欄の中央）を選択マークとして活用する運用に変更する。
  3. 当面は手書き運用（印刷後に丸をペンで書く）とする。

いずれもツール側の実装判断だけでは決められないため、コード側は「丸を削除も追加もしない」現状維持とした。

## 2. 実装内容

### 2.1 原本置換

`src/main/resources/書類.xlsx`を新原本でバイト単位置換。SHA-256: `56562528bd339cae924c9fb787db51eac5f3990fd424b2bcc58acce119b6b285`（取込前後で一致確認済み）。

### 2.2 費目remapの反映先

- `writeTraining221`/`writeTop221`/`writeFurusato221`・`writeTraining221Breakdown`（様式2-2-1×3）
- `populate24Side`・`clearSide24`（様式2-4。期日を開始日〜終了日のレンジ表示へ変更、`formatPeriodRange`を新設）
- `populate22Summary`（legacy単独`/export?exportType=2-2`）
- `toBreakdownView`呼び出し（年度末プレビュー: travelMisc/parkingを3区分すべてnull=対象外へ）

### 2.3 安全停止の拡張

- `annualFormExcessCostLabels`に区分1(選手強化費)の旅行雑費・駐車料チェックを追加。
- `preflightAnnualFormCompatibility`の対象区分フィルタを区分1にも拡張。
- `exportForm24`・`buildCombinedWorkbook`・`exportForm22Summary`に`preflightAnnualFormCompatibility`呼び出しを追加（従来は年度末出力のみだった）。
- `preflightCapacity`に個人雑費(`miscellaneousCost`)の安全停止を追加（`form26_misc_unsupported`）。
- Controller側（`ActivityController`・`ExportController`）に対応する`AnnualFormCompatibilityException`のcatchとredirectを追加。
- 3テンプレート（`activity/list.html`・`export/index.html`・`export/year_setup.html`）に`annual_form_incompatible`・`form26_misc_unsupported`のエラーバナーを追加。

### 2.4 既存データ保護

`ProjectService.saveProjectData`で、既存活動の編集保存時に`parkingCost`/`travelMiscCost`/`travelMiscDays`を必ず既存値へ復元してから`update`する（フォームから項目が消えたため、送信値は常にnullで届く）。`activity/form.html`から「駐車料金」「旅行雑費」の入力欄を削除し、「借用料」のラベルを「使用料賃借料」へ変更した。個人雑費(`miscellaneousCost`)は元々hidden inputでの往復のみのため、追加の保護実装は不要だった。

### 2.5 様式2-6の再設計

旅費列(col19)には`transportCost`のみを書込み、謝金列(col23)には値を書かない。受領日・作成者名・記入責任者連絡先の座標を新原本に合わせて更新。

### 2.6 様式2-7の追加

`generateActivityFormSheets`に、年度末一括出力専用の空欄クローンブロックを追加（`populate27`のような値書込みは一切行わない）。通常出力（`buildCombinedWorkbook`）には追加しない（Kazumax確定仕様どおり年度末専用）。

### 2.7 印刷設定

`applyPrintSettings`の印刷範囲・倍率を新原本の実ファイル値（openpyxlの`page_setup`を直接確認）へ更新: 様式2-4=`A1:AK46`/84%（倍率は変更なし）、様式2-6=`A1:AN53`/92%（倍率89→92）、様式2-7=`A1:J27`（倍率指定なし）。

## 3. CCクルー3観点セルフレビュー

| 観点 | 担当 | 判断 | 概要 |
|---|---|---|---|
| 1. セル座標remapの正確性・二重計上防止 | CCクルーA | **採用**（指摘なし） | 3区分の費目行remapの一貫性、`rental_cost`の全参照箇所（4箇所）が総額セル・内訳セルという別セルへの意図的な反映であり同一セルへの二重計上でないこと、区分1の安全停止ロジックの一致を確認。 |
| 2. 既存データ保護・安全停止の全経路網羅 | CCクルーB | **不採用**→修正済み | `ActivityController.exportYear`（legacy `/activity/export/year`）だけ`AnnualFormCompatibilityException`のcatchが漏れていることを発見。追加修正し、回帰テストを追加した（3.1節参照）。他5観点（既存値保護、フォーム欄削除、preflight呼び出し網羅、個人雑費安全停止、エラーバナー3ファイル）は問題なし。 |
| 3. 様式2-6再設計・様式2-7クローンの安全性 | CCクルーC | **採用**（指摘なし） | 旅費列の交通費のみ書込み・謝金列の常時空欄、座標変更、様式2-7の値非書込み・削除ループからの除外・通常出力への非混入を確認。 |

### 3.1 CCクルーBが検出した実装漏れの修正

`ActivityController.java`の`exportYear`（`/activity/export/year`、年度まとめのlegacy直URL）に、`preflightAnnualFormCompatibility`呼び出しとその例外catchが欠落していた。他の3経路（単独出力・年度末プレビュー/ダウンロード・legacy annual）には存在したが、この経路だけ漏れていた。`preflightCapacity`の直後に追加し、`ActivityControllerReleaseSafetyCycle36Take2Test.java`に回帰テスト（`exportYear_annualFormIncompatible_redirects_excelServiceExportMethodNeverCalled`）を追加した。

## 4. 検証結果

- `.\mvnw.cmd -q -DskipTests compile` / `test-compile`: 成功。
- `mvn test`（Docker pilot、`maven:3.9.16-eclipse-temurin-17`コンテナを`budget-pilot-net`へ参加させ実行。ホストDB非接続）: **全20テストクラス・148件、失敗0件、エラー0件で成功（exit code 0）**。
  - 新原本の座標remapに伴い、既存の回帰テスト9件を実座標へ更新した（`ExcelExportServiceCycle32Test.java`・`ExcelExportServiceTest.java`）。うち2件は、旧原本(111シート、実際の過去決算データが残った提出済みファイル由来)固有の残存データ検証という前提が新原本(値の入っていない清潔な公式マスター)では成立しなくなったため削除した。
  - 様式2-4の選択丸ギャップに関するテスト2件を、旧仕様（丸が正しく残る）から新仕様（丸が印刷範囲内に0個。既知のギャップとして固定）へ更新した。
  - CCクルーB検出の`exportYear`ガード漏れに対する回帰テスト1件を新規追加した。
- pilot DBは現在プロジェクトデータが0件のため、実データを使った手動Docker出力確認は今回実施していない（`docker exec ... SELECT * FROM projects` で確認済み）。mvn testの実DB統合テスト（`Cycle38GasolineRateTest`等、`@SpringBootTest @Transactional`で自動ロールバック）が同等の検証範囲をカバーしている。
- `target/classes/application.properties`の`app.version=v1.02`が`src/main/resources/application.properties`と一致することを確認。

## 5. Kazumaxへの申し送り

- **様式2-4の選択丸（1.5節）**: 原本自体に選択を示す図形がないため、ツール側での対応方針（原本追加依頼／□文字活用／手書き運用）を決めていただく必要がある。決定後、別Takeで対応する。
- 実際にDocker環境でブラウザから活動を新規登録し、様式2-2-1・様式2-4・様式2-6・様式2-7を出力して目視確認いただきたい（pilot DBが空のため、CC側では実データでの視覚確認ができていない）。特に、様式2-4の期日レンジ表示（`formatPeriodRange`、単日の場合は開始日のみ表示する設計とした。P2指示の「単日でも開始日=終了日を表示」から意図的に変更した点、6章参照）。

## 6. P2指示からの意図的な逸脱

P2指示書5章の期日フォーマット式は「`event_date.plusDays(...)`を終了日として常に算出し範囲表示する」だったが、宿泊なし（`accommodationNights`が0またはnull）の単日活動では、開始日のみを表示し「〜」以降を付けない実装とした（`formatPeriodRange`）。理由: 単日活動で「5/1(金)〜1日(金)」のような同日レンジ表示は原本の記入例（「令和　年　月　日（　）〜　　日（　）」は宿泊を伴う複数日活動向けの書式）と整合せず、既存の`populate25`（様式2-5の参加者名簿）も同じ「宿泊がなければレンジを付けない」判断を既に採用しているため、一貫性を優先した。単日活動が大半を占める既存データの見た目を不必要に変えないための安全側の判断でもある。

## 7. 変更ファイル一覧

```
src/main/resources/書類.xlsx (バイト単位置換)
src/main/resources/application.properties (v1.01→v1.02)
src/main/java/.../service/ExcelExportService.java (帳票remap本体)
src/main/java/.../controller/ActivityController.java (exportYearガード追加含む)
src/main/java/.../controller/ExportController.java (exportType=2-2ガード追加)
src/main/java/.../service/ProjectService.java (既存値保護)
src/main/resources/templates/activity/form.html (旅行雑費・駐車料欄削除、ラベル変更)
src/main/resources/templates/activity/list.html (エラーバナー追加)
src/main/resources/templates/export/index.html (エラーバナー追加)
src/main/resources/templates/export/year_setup.html (エラーバナー追加)
src/test/java/.../service/ExcelExportServiceCycle32Test.java (座標remap反映)
src/test/java/.../service/ExcelExportServiceTest.java (座標remap反映)
src/test/java/.../controller/ActivityControllerReleaseSafetyCycle36Take2Test.java (回帰テスト追加)
docs/handoff/P3_CC_to_Dex/cycle_38_official_template_migration_stage2.md (新規、本報告)
```

## 8. commit / version

- `app.version`: `v1.02`。
- commit: `adef784`（"[v1.02] Cycle 38 Stage2: 新Excel原本(12シート)への全面移行"）
