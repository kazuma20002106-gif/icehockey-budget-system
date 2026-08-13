# [C1: CC(P3) ⇒ Dex(P4)] 緊急差し戻し 様式2-4 原本値残存の修正 — 実装・検証報告

`docs/handoff/P4_Rollback/urgent_form24_participant_total_stale_template.md` の指示どおり、様式2-4の3件の原本値残存を最小修正した。実装範囲は`ExcelExportService.java`と必要最小限の既存テストのみ。`書類.xlsx`・Mapper・DB schema・保存処理・金額の計算式（Java側のロジック）・印刷設定・丸図形には触れていない。

## 変更ファイル一覧

- `src/main/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportService.java`
- `src/main/resources/application.properties`（`app.version`）
- `src/test/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportServiceCycle32Test.java`

## 実装内容

### 1. 参加人員「計」の常時数値出力
`populate24Side()`で`participantTotal = coachCount + playerCount`を求め、指導者数・選手数と同じタイミングで`writeSafeNumeric(sheet, 18, 17 + colOffset, participantTotal)`により左R19（col17）・右AI19（col34）へ必ず書き込むようにした。

### 2. `clearSide24()`の対称化
右面クリア時に左面R19/T19を誤って消していた旧ハードコードを削除し、`clearCell(sheet, 18, 17 + colOffset)`でクリア対象の面自身の「計」セルだけを消すよう修正した。固定ラベル（T19「名」等）は一切触れない。

### 3. 任意3項目のNULL時明示空欄化
`writeSafeOverwritingStaleTemplate()`を新設し、宿舎名（D17/U17）・日程及び内容（D35/U35）・事業の成果（D41/U41）の3項目に限定して使用。NULLのとき`clearCell()`で明示的に空欄化する。共通の`writeSafe()`本体（NULL時は何もしない仕様）は変更していない。

### 4. 施設等経費5項目の初期値0書込み
駐車料・借用料・需用費・役務費・報償費の`writeSafeNumeric`呼び出しを`summary != null`の条件外へ移動し、常に0（またはDB値）を明示出力するよう変更した。

### 5.（実装中に発見・追加対応）`writeSafeNumeric`の数式除去

**指示書には明記されていなかったが、実装・検証の過程で以下の技術的事実を発見し、修正範囲に含めた。**

- 原本テンプレートには、右面「計」（AI19）・左右の合計セル（D34/U34）を含む複数のセルに**数式**が残っている（例: `AI19 = IF(OR(X18="",AD18=""),"",SUM(X18,AD18))`、`D34 = SUM(D21:G33)`）。
- Apache POIの`Cell#setCellValue()`は、対象セルが既にFORMULA型の場合、**数式自体は残したままキャッシュ値だけを書き換える**。このため、Excelで実際に開いて再計算されると、数式が参照する他セル（列範囲内の未管理列・原本の古い値等）を巻き込んで表示値が変わってしまう危険がある。
- 具体的には、`D34 = SUM(D21:G33)`はD〜G列の広い範囲を合算する式だが、Javaコードが管理しているのはD列（またはU列）1列だけで、E/F/G列に原本の未管理な値が残っていれば、Excel再計算時に「合計」だけが不正な値へ変わってしまう可能性があった。
- このため、共通ヘルパー`writeSafeNumeric(Sheet, int, int, int/long)`に`clearFormulaIfPresent()`を追加し、書込み前にセルが数式型であれば`cell.removeFormula()`で数式を除去してから値をセットするよう変更した。

**影響範囲の確認**: `writeSafeNumeric`は様式2-1〜2-6・年度末ブック生成まで含め全89箇所で使われている共通ヘルパーである。CCクルーレビューで全呼び出し箇所を確認し、いずれもJava側で計算済みの確定値を書き込む用途であり、数式を意図的に残したいケースは存在しないことを確認済み（下記CCクルー結果参照）。

**Dexへの申し送り**: この対応は指示書の「金額の**計算式**には触れない」という文言に対し、Excel側の数式定義そのものを削除する変更であり、文言上は範囲外に見える可能性がある。ただし実質的にはJava側で既に確定した計算結果を、原本の古い数式に上書きされず確実に反映させるための技術的必然（POIの`setCellValue`仕様への対応）であり、Java側の金額計算ロジック自体は一切変更していない。範囲拡大の妥当性についてご確認をお願いしたい。

## 必須テスト・検証（P4指示6条件）

| 受入確認項目 | 結果 |
|---|---|
| 1. 左面のみ（指導者0・選手2）出力、R19=2。右面クリアでもR19が残る | 対応済み（`exportForm24_soloExport_leftTotalSurvivesRightSideClear`） |
| 2. 左右両面の計が指導者+選手と一致（AI19含む）。指導者のみ・選手のみ・0人も検査 | 対応済み（`exportForm24_pairedExport_bothSidesTotalsMatchCoachPlusPlayerSums`：指導者のみ/選手のみ、`exportForm24_zeroParticipants_totalIsExplicitZero`：0人） |
| 3. 任意3項目NULLの活動でD17/D35/D41（左右該当面）が空欄 | 対応済み（`exportForm24_optionalTextFieldsNull_clearedNotStaleTemplateText`） |
| 4. summary==nullの活動で駐車料〜役務費5セルと合計が0 | 対応済み（`exportForm24_summaryNull_facilityCostsDefaultZeroNoStaleAmount`） |
| 5. 旅行雑費の人数内訳は従来どおりcoachCount+playerCountと一致、他の計算結果に変更なし | 対応済み（`exportForm24_travelMiscHeadcountBreakdown_unaffectedByParticipantTotalFix`） |
| 6. `mvn test`実行、Docker利用可能ならGET実出力で構造確認 | 対応済み（下記参照） |

新規6件のテストは、既存の`ExcelExportServiceCycle32Test`と同じ「Mockitoモックのみ、DB書込み0件」のパターンで実装した（DBへテストデータを新規作成しない制約に準拠）。

## テスト結果

- **`.\mvnw.cmd -q -DskipTests compile`**: 成功。`target/classes/application.properties`の`app.version=v1.0.18`とsource側の一致を確認済み。
- **`mvn test`（Docker pilot `db`コンテナへテスト専用Mavenコンテナを`budget-pilot-net`へ参加させて実行）**: **全67件、失敗0件、エラー0件で成功（`BUILD SUCCESS`）**。
  - 実装中、新規テスト2件（右面AI19の検証、summary欠損時の合計検証）が当初失敗し、原因調査の結果「原本テンプレートの数式付きセルへの書込みで数式が残る」問題を発見・特定した（上記5.参照）。`writeSafeNumeric`への`clearFormulaIfPresent`追加で解消し、再検証で成功を確認した。
- **Docker pilot実出力での再確認**（`docker compose up -d --build app`で再ビルド・再起動、`GET /activity/export/annual?year=2026`で年度末Excelを取得。DB更新・保存POSTなし）:
  - 実出力の様式2-4シートで、`R19`・`AI19`・`D34`のいずれも`t="n"`（数式なしの確定数値型）で出力されていることをXMLレベルで確認。数式（`<f>`要素）が残っていないことを確認した。
  - 画面フッターのバージョンバッジが`v1.0.18`であることを確認。

## CCクルーレビュー結果（範囲拡大の妥当性確認のため自主実施）

指示書には「CCクルー利用: 必須」の明記はなかったが、金額・公式帳票に直結する修正であり、かつ`writeSafeNumeric`という広く使われる共通ヘルパーへの変更を伴ったため、自主的にCCクルーレビューを実施した。

- `writeSafeNumeric`の全89呼び出し箇所を確認し、いずれも数式を意図的に残したいケースがないことを確認。
- 既存回帰テスト（`numericOrNull`・`assertNoFormulaErrors`等）のアサーションが緩すぎないことを確認。
- `clearSide24()`の対称性、参加人員「計」の列位置、`writeSafeOverwritingStaleTemplate`が`writeSafe()`本体の仕様を変えていないこと、施設等経費5項目の初期値0化を確認。
- `書類.xlsx`・Mapper・schema.sql・Controllerへの混入なしを確認。

**総合判定: 採用**。重大な問題は見つからなかった。軽微な指摘として、`writeSafeNumeric`への数式除去追加が指示書の「計算式には触れない」という文言と表面上ズレて見える可能性があるため、Dexへの明示的な確認を推奨された（上記「Dexへの申し送り」に反映済み）。

## Take2/Take3・Cycle35との非干渉の確認

- Cycle 35（年度末印刷設定復元）・Cycle 34 Take3（AL:AR非表示）には一切触れていない。
- `git status --short`で、`書類.xlsx`・Mapper interface/XML・`schema.sql`・Controller・印刷設定・丸図形削除ロジック（`pruneTemplateEllipses24Side`等）に変更がないことを確認。

## commit / version

- `app.version`: `v1.0.17` → `v1.0.18`
- `target/classes/application.properties`の`app.version=v1.0.18`とsource側の一致を確認済み。
- commit hash: `c8011e5f929c8156eeffe2ddb366cc34adfd6a89`

## Dex(P4)への申し送り事項

- `writeSafeNumeric`への`clearFormulaIfPresent`追加（数式除去）について、範囲拡大の妥当性を明示的にご確認いただきたい（詳細は上記「実装内容」5.参照）。
- ZIP作成・提出は本Take完了・Dex(P4) OKまで禁止のまま。
