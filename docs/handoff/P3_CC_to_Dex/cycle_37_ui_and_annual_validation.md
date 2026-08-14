# [C37: CC(P3) ⇒ Dex(P4)] UIと年度末出力の安全停止 — 実装・検証報告

`docs/handoff/P2_Dex_to_CC/cycle_37_ui_and_annual_validation.md` の指示どおりF-1〜F-3を実装した。`書類.xlsx`・`schema.sql`・`mapper/*.xml`・保存系Service/Mapper・Docker設定・バッチ・配布ZIP・`.env`・版番号は一切変更していない。

## 変更ファイル一覧

- `src/main/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportService.java`
- `src/main/java/com/miyazaki/icehockey/budgetsystem/controller/ExportController.java`
- `src/main/java/com/miyazaki/icehockey/budgetsystem/controller/ActivityController.java`（legacy `/activity/export/annual` に必要な最小限のみ）
- `src/main/resources/templates/activity/list.html`
- `src/main/resources/templates/export/year_setup.html`
- `src/test/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportServiceCycle32Test.java`
- `src/test/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportServiceTest.java`
- `src/test/java/com/miyazaki/icehockey/budgetsystem/controller/ExportControllerCycle37AnnualFormCompatibilityTest.java`（新規）
- `src/test/java/com/miyazaki/icehockey/budgetsystem/controller/ActivityControllerReleaseSafetyCycle36Take2Test.java`
- `docs/handoff/CURRENT_STATUS.md`

`git status --short -- src/` で上記以外に差分がないことを確認済み。`src/main/resources/application.properties`（`app.version` の `v1.00` への更新）は別セッション（リリース工程）由来のため、今回のcommit対象に含めていない。

## 実装した例外/検査の型とガード順序

- `ExcelExportService.AnnualFormCompatibilityException`（`incompatibilities: List<AnnualFormIncompatibility>`を保持。各要素は`projectName`/`budgetTypeLabel`/`excessCostLabels`のみで金額は持たない）。
- `preflightAnnualFormCompatibility(List<Integer>)`: 読み取り専用の事前検査。`annualFormExcessCostLabels(budgetTypeId, summary, participantCount)`という共有privateメソッドでルール（トップチーム活用=旅行雑費・駐車料金／ふるさと=借用料・駐車料金・報償費）を一本化し、既存の`populateAnnual221()`内の判定（旧`IllegalStateException`直書き）もこのメソッド経由で同じ例外を投げるよう置き換えた。
- ガード順序（P2指示どおり）:
  1. 対象0件停止
  2. 操作ユーザー有効性ガード
  3. 正式活動名ガード
  4. 人数上限ガード
  5. **年度末費目適合性ガード（今回追加）**
  6. プレビュー生成またはExcelダウンロード
- `ExportController#yearPreview`・`#yearDownload`の両方で5をExcel生成前に呼ぶ。`ActivityController#exportAnnual`（legacy）にも同じ検査を`preflightCapacity`直後・header設定前に追加。`/activity/export/year`は年度末2-2-1を生成しないためF-3の対象外とし、変更していない。
- `buildAnnualClosingWorkbook()`の先頭でも同じpreflightを最終防御として呼ぶため、Controller側の検査を経由しないlegacy経路や直接Service呼び出しでも安全に停止する。

## F-1: 対象4セルの書式比較結果

`populate24Side()`のD35/U35（日程及び内容）・D41/U41（事業の成果）書込み直後に、新規`applyLeftAlignment()`ヘルパーを追加した。`cell.getCellStyle().setAlignment(...)`のように既存スタイルを直接変更せず、`workbook.createCellStyle()` + `cloneStyleFrom()`で対象セル専用の新規`CellStyle`を作ってから`HorizontalAlignment.LEFT`だけを設定する。

Docker pilot実出力（`GET /activity/1/export?form=2-4`）のXMLを直接展開して確認した結果:

- D35は新規スタイルID`1039`、D41は`1040`が割り当てられ、いずれも`horizontal="left"`。
- 同じ`<xf>`定義内の`fontId`・`fillId`・`borderId`・`vertical`・`wrapText`は、変更前（未修正の右面U35=343・U41=532、テンプレート原本相当）と完全一致。横位置のみが変わっている。
- 単体テストでも、`writeSafeOverwritingStaleTemplate()`による罫線4辺・塗り・縦位置・折返し・表示形式の非変更、およびnull時の空欄化（既存安全性）を回帰確認した。

## F-2: 360px/1280pxの確認方法と結果

Docker pilot上の`/activity`を、Browser paneのJavaScript実行で確認した（`.sticky-table-wrap`のcomputed styleと、Bootstrapドロップダウンの実際のDOM状態・`getBoundingClientRect()`を直接検査）。

- 1280x800: `.sticky-table-wrap`の`max-height`が`none`になっていることを確認。「出力▼」ドロップダウンをクリックし、4項目（まとめて（2-4〜2-6）／様式2-4のみ／様式2-5のみ／様式2-6のみ）すべてがDOM上に存在し、`class="dropdown-menu dropdown-menu-end show"`で表示され、bounding rectがビューポート内（top=444.8, bottom=607.8, viewport高さ800）に収まっていることを確認。
- 360x640: 同様に4項目すべてが表示され、`show`クラスが付与されていることを確認。この時のbounding rect（bottom=986.7）はビューポート高さ640を超えるが、`.sticky-table-wrap`にoverflow-y制限がなくなったため通常のページスクロールで到達可能（従来の固定高+overflow-y:autoの下では、スクロール可否に関わらずメニュー自体が枠外に切れて操作不能だった）。

表の列・操作ボタン・既存URL/POST先・印刷状態トグル・選択削除JSは変更していない。

## F-3で停止した時のURL・表示文・DB不変の証拠

Docker pilot DBの実データに、F-3が対象とする不適合（id=3, budget_type_id=2「トップチーム活用」, 活動名「遠征試合」（正式名）, `parking_cost=4`）が実在することを確認し、これを使って実機検証した。

- `POST /export/year/download`（該当活動を含む年度2026）: `HTTP 302` → `Location: http://localhost:18080/export/year/setup?year=2026&scope=all_year&...&error=annual_form_incompatible`（活動名・費目名・金額はURLに一切含まれない）。
- `GET /export/year/setup?year=2026&scope=all_year&error=annual_form_incompatible`: 画面に「遠征試合（トップチーム活用事業）：駐車料金」という活動名・補助金区分・実際の禁止費目のみを含む案内と、「金額は変更されていません。活動を編集し、提出先の扱いを確認してから再度出力してください。」の文言を確認。
- `GET /activity/export/annual?year=2026`（legacy）: `HTTP 302` → `Location: http://localhost:18080/activity?year=2026&error=annual_form_incompatible`（従来の白い500画面は発生しない）。
- DB不変の証拠: 上記確認はすべてGETまたは読み取り専用のダウンロード試行であり、`preflightAnnualFormCompatibility`自体もMapperの更新系メソッド（`update`等）を呼ばないことをMockitoの`verify(..., never()).update(...)`で単体テスト済み。確認後のpilot DBデータ（id=1,2,3,5,6の`projects`・`project_summary_expenses`）は変更・削除しておらず、そのまま残している。

## 必須テスト

| 受入確認項目 | 結果 |
|---|---|
| F-1: 左右両面D35/U35/D41/U41の`HorizontalAlignment.LEFT`確認 | `exportForm24_scheduleAndOutcomeCells_leftAlignedOnBothSides` |
| F-1: フォント・罫線4辺・塗り・縦位置・wrapText・データ形式が変わらないこと | `exportForm24_scheduleAndOutcomeCells_otherStyleAttributesUnchanged` |
| F-1: null時に原本文言が残らず空欄となる既存安全性 | `exportForm24_scheduleAndOutcomeNull_clearedNotStaleTemplateText_evenWithAlignmentChange` |
| F-3 Controller: 不適合例外→302・`/export/year/setup`・`error=annual_form_incompatible`・`scope=all_year`維持 | `ExportControllerCycle37AnnualFormCompatibilityTest`(`yearPreview_annualFormIncompatible_...`、`yearDownload_annualFormIncompatible_...`) |
| F-3 Controller: `buildAnnualPreview`/`exportAnnualClosingBook`が呼ばれないこと | 同上（`verify(..., never())`） |
| F-3 Controller: 不適合がなければ従来どおりプレビューへ進む | `yearPreview_compatibleData_proceedsToPreview` |
| F-3 Controller: 操作ユーザー未設定・非正式名・人数超過の各ケースで、新ガードより前に停止し年度末適合性検査が呼ばれないこと | `yearPreview_activeUserNull_...`、`yearPreview_nonOfficialName_...`、`yearPreview_capacityExceeded_...`（いずれも`verify(..., never()).preflightAnnualFormCompatibility(...)`） |
| F-3 legacy: `/activity/export/annual`で不適合例外→Excelバイト列を出力せず302（エラーコード付き） | `ActivityControllerReleaseSafetyCycle36Take2Test.exportAnnual_annualFormIncompatible_...` |
| F-3 Service: トップチーム活用（旅行雑費のみ／駐車料金のみ／両方）、ふるさと（借用料/駐車料金/報償費の各単独・複数） | `ExcelExportServiceCycle32Test.preflightAnnualFormCompatibility_*`（8件） |
| F-3 Service: 適合データは例外を投げない | `preflightAnnualFormCompatibility_compatibleData_doesNotThrow` |
| F-3 Service: 検査前後でMapperの更新系メソッドを呼ばない | `preflightAnnualFormCompatibility_neverCallsAnyMapperUpdateMethod` |
| F-3 Service: 適合データは年末Excelの金額・数式・既存印刷設定テストを通る | `ExcelExportServiceTest`の実DB回帰テスト2件（正式名かつ費目適合の実データのみへフィルタして継続、下記参照） |

## 実装中に発見した既存テストとの衝突・対応

pilot DBの実データ（id=3, budget_type_id=2「トップチーム活用」, 名称「遠征試合」（正式名）, `parking_cost=4`）が、F-3が対象とする不適合データそのものであることが判明した。`ExcelExportServiceTest.java`の実DB全件を対象とする回帰テスト2件（`annualClosingBook_form24to26_printSettingsUnchangedByHotfix`、`annualClosingBook_realData_hasNoFormulaErrorsAndPreservesLegitimateValues`）は、Cycle 36で追加した正式名フィルタに加えてこのデータも含めて`exportAnnualClosingBook`を呼んでいたため、F-3導入により`AnnualFormCompatibilityException`で失敗した。これらのテストの本来の目的は正式データに対する印刷設定・数式回帰確認であるため、`ExcelExportService#preflightAnnualFormCompatibility`をそのまま1件ずつ呼んで判定する`isAnnualFormCompatible()`ヘルパーを追加し、対象を「正式名かつ費目適合」の実データのみへ絞り込んだ（検証意図は変えていない。ルールをテスト側で重複定義もしていない）。

## テスト結果

- **`.\mvnw.cmd -q -DskipTests compile`**: 成功。
- **`mvn test`（Docker pilot、`SPRING_DATASOURCE_URL/USERNAME/PASSWORD`を明示指定して実行）**: **全134件、失敗0件、エラー0件で成功（exit code 0）**。テストクラス18件（Cycle36 Take3の114件から20件増）。
- **Docker pilot実出力での確認**（`docker compose up -d --build app`で再ビルド・再起動）: 上記「F-1」「F-2」「F-3で停止した時のURL・表示文・DB不変の証拠」を参照。

## 未実施の実機確認・Kazumaxが行う最小チェック

- Excelファイル自体をExcel/LibreOfficeで開いての目視確認は、CCの環境にExcel/LibreOfficeが存在しないため未実施。XMLレベルでの書式比較（上記F-1）とテストで代替した。Kazumax確認レベル: **軽い確認**。様式2-4の「日程及び内容」「事業の成果」欄が左詰めで表示され、他のセル（金額・日付・宿泊名等）の見た目が変わっていないことを、実際にExcelで開いて1〜2枚だけ確認いただきたい。
- F-2のドロップダウン操作は、JavaScript経由でのDOM状態確認（bounding rect・class）で行い、実際のマウス/タップ操作での目視確認は行っていない。Kazumax確認レベル: **軽い確認**。スマホ・PCそれぞれで「出力▼」を押して4項目が選べることを一度確認いただきたい。
- F-3は、Docker pilot DBに実在した不適合データ（id=3）を使って実機確認済みのため、追加確認は不要（**確認不要**）。

## commit / version

- `app.version`: `v1.0.18`のまま（`application.properties`の`v1.00`更新は別セッション由来で、このcommitには含めていない）。
- commit hash: （このファイルのcommit後に追記）
