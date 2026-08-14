# [C36: CC(P3) ⇒ Dex(P4)] リリース前の提出漏れ・金額漏れ防止ガード — 実装・検証報告

`docs/handoff/P2_Dex_to_CC/cycle_36_release_safety_fixes.md` の指示どおり、F-1〜F-5を実装した。`書類.xlsx`・`費用書類.xlsx`・DB schema・Mapper XML・SQL・Docker・既存の金額計算式・セル座標・印刷設定・図形・legacy URL・`app.version`(v1.0.18のまま)・ZIPには一切触れていない。

## 変更ファイル一覧

- `src/main/java/com/miyazaki/icehockey/budgetsystem/controller/ExportController.java`
- `src/main/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportService.java`（F-5の副作用なし検証追加のみ）
- `src/main/resources/templates/export/index.html`
- `src/main/resources/templates/export/year_setup.html`
- `src/main/resources/templates/export/year_preview.html`
- `src/main/resources/templates/activity/form.html`
- `src/test/java/com/miyazaki/icehockey/budgetsystem/controller/ExportControllerCapacityTest.java`（既存テストへactiveUserスタブ追加。理由は下記参照）
- `src/test/java/com/miyazaki/icehockey/budgetsystem/controller/ExportControllerReleaseSafetyCycle36Test.java`（新規）
- `src/test/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportServiceCycle32Test.java`（正式活動名の設定追加＋F-5単体テスト追加）
- `src/test/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportServiceTest.java`（実DB全件テスト2件を正式名のみへ絞り込み）
- `src/test/java/com/miyazaki/icehockey/budgetsystem/TemplateContentCycle36Test.java`（新規）
- `docs/handoff/CURRENT_STATUS.md`

## 実装内容

### F-1: 旧「様式2-2」選択肢を通常の出力画面から外す
`export/index.html`の出力様式セレクトから`<option value="2-2">`のみを削除し、年度末決算ファイル導線の直下に「正式な様式2-2は年度末決算ファイル出力からのみ作成できる」旨を追記した。`ExportController#download`の`exportType=2-2`分岐、`ExcelExportService#exportForm22Summary`、既存URL、`ActivityController`側のlegacy出力は一切変更していない。

### F-2: `scope=all_year`の編集往復・エラー遷移保持
`yearSetup`(GET)に`scope`パラメータを追加し、`all_year`以外(空欄含む)は`filtered`へ正規化してmodelへ入れる。`year_setup.html`のhiddenは静的`value="filtered"`から`th:value="${scope}"`へ変更。`year_preview.html`の「条件を編集」リンクに`scope=${scope}`を追加。`noDataRedirectUrl`/`setupRedirectUrl`のシグネチャに`scope`を追加し、no_data・容量超過・F-3(user_required)・F-5(non_official_name)のすべてのredirectで`scope`を含む全パラメータを保持するようにした。「黙ってfilteredへ戻す」実装は行わず、`year_setup.html`に`all_year`表示時だけ「絞り込み条件に戻す」明示ボタンを追加した（クリック時のみ`filtered`へ切替）。

### F-3: 操作ユーザー未設定なら、サーバーでダウンロードを止める
`download()`・`yearPreview()`・`yearDownload()`の3経路すべてで、レスポンスのcontent type設定・Excel service呼び出しより前に`userSettingService.getActiveUser()`を検査する`isUsableActiveUser()`ヘルパーを追加した。`activeUser == null`、氏名が空白のみ、または電話番号が空白のみの場合は元の画面へredirectし、`操作ユーザー（責任者名・電話番号）が未設定です。右上の操作ユーザーから登録してから出力してください。`を表示する。redirectでは通常出力の6条件・年度末のF-2 `scope`を含む全入力値を保持する。`yearPreview()`は`GlobalControllerAdvice`に依存せず、`model.addAttribute("activeUser", activeUser)`を自身でも行い二重防御にした。設定済みの場合の処理順・ファイル名・金額・Excel生成は変更していない。

### F-4: 報償費を施設その他経費で入力可能にする
`activity/form.html`の`hidden`だった`summary.compensationCost`を削除し、同じ「施設・その他経費」グループに既存の駐車料等と同じ見た目・`cost-input`クラスの可視numberinputを追加した。属性は`type="number"`, `name="summary.compensationCost"`, `min="0"`、既存の`th:value`を維持。ラベルは「報償費（円）」、ⓘに「講師・謝金など。使わない場合は0円のまま保存します。」を明示。Controller/Service/Mapper/DB/ExcelExportServiceは変更していない。

### F-5: 非正式な活動名なら様式2-4を含む出力を安全停止する
`ExcelExportService`に`preflightOfficialProjectNames(List<Integer>)`（副作用なし、活動名が完全一致で「強化練習」または「遠征試合」のいずれかのみ許可）と`NonOfficialProjectNameException`を追加した。この検証を、様式2-4を含む全生成経路（`exportForm24`・`buildCombinedWorkbook`(=`exportAllFormsForProjects`/`exportYearlySummary`の共通経路)・`buildAnnualClosingWorkbook`(=`exportAnnualClosingBook`/`buildAnnualPreview`の共通経路)）の先頭に置いた。これにより、`ExportController`が変更していない`ActivityController`の legacy 経路（`/activity/export?form=2-4`、`/activity/export/year`、`/activity/export/annual`）も含め、Controllerごとの個別対応なしに一括で安全停止される。`ExportController`側でも`download()`・`yearPreview()`・`yearDownload()`の様式2-4を含む経路（`exportType=2-4`または`all`、年度末は常に）で明示的に`preflightOfficialProjectNames`を呼び、分かりやすいredirect(`活動名が正式ではありません。活動入力画面で「強化練習」または「遠征試合」に修正してから出力してください。`)にしている。2-2のみ・2-5のみ・2-6のみの出力にはこの停止を掛けていない。活動名・DB値・図形座標・○の位置は一切自動補正していない。

## 実装中に発見した既存テストとの衝突・対応

Docker pilot DBの活動データを確認したところ、複製検知機能のテスト用に意図的に作成されたと見られる非正式名の活動（id=195, 「[コピー] 強化練習」）が既に存在していた。`ExcelExportServiceTest.java`の実DB全件を対象とする回帰テスト2件（`annualClosingBook_form24to26_printSettingsUnchangedByHotfix`、`annualClosingBook_realData_hasNoFormulaErrorsAndPreservesLegitimateValues`）はこのデータを含めて`exportAnnualClosingBook`を呼んでいたため、F-5により`NonOfficialProjectNameException`で停止し失敗した。これらのテストの本来の目的は正式データに対する印刷設定・数式回帰確認であるため、対象を正式名（強化練習/遠征試合）のみへ絞り込むよう修正した（検証意図は変えていない）。また`ExcelExportServiceCycle32Test.java`のMockito製`Project`オブジェクトも、名前未設定のままだと様式2-4関連の全テストがF-5で弾かれるため、正式名「強化練習」を設定するよう修正した。1件（`exportForm24_keepMatchingSelectionCircle_survivesStrayPruning`）は、正式名を設定したことで原本に実在する`PROJECT:強化練習`の選択丸も新たにkeep対象となり、期待値を1個から2個へ修正した（原本drawing XMLで実在を確認済み、CCクルーでも検証済み）。

## テスト（必須1〜6条件）

| 受入確認項目 | 結果 |
|---|---|
| 1. F-1: 通常出力に`value="2-2"`が存在しない、年度末導線に案内がある | `TemplateContentCycle36Test`(`exportIndex_doesNotOfferLegacyForm22Option`等) |
| 2. F-2: `scope=all_year`往復保持、no_data/capacity/非正式名redirectでも維持、日本語事業名を含む | `ExportControllerReleaseSafetyCycle36Test`(`yearSetup_scopeAllYear_modelKeepsAllYear`等) |
| 3. F-3: activeUser null/氏名空白/電話空白で通常・年度末downloadがredirectしExcel serviceを呼ばない。設定済みは既存経路へ進む | `ExportControllerReleaseSafetyCycle36Test`(`download_activeUserNull_...`等)、`ExportControllerCapacityTest`(既存テストにusableUserスタブ追加で確認) |
| 4. F-4: `summary.compensationCost`がvisible number inputでhidden重複なし | `TemplateContentCycle36Test`(`activityForm_compensationCostIsVisibleNumberInput_notHidden`等) |
| 5. F-5: `[コピー] 強化練習`を含む場合は2-4/まとめて/年度末プレビュー/年度末downloadが停止。正式名では停止しない。2-5だけ・2-6だけでは停止しない | `ExcelExportServiceCycle32Test`(`preflightOfficialProjectNames_*`等)、`ExportControllerReleaseSafetyCycle36Test`(`download_form24_nonOfficialName_...`、`download_form25Only_doesNotCheckOfficialProjectName`) |
| 6. Docker pilotの隔離DBで`mvn test`がexit code 0 | 下記参照 |

DB書込みを伴うテストはすべてMockitoモックのみ（`ExportControllerReleaseSafetyCycle36Test`は`@WebMvcTest`+`@MockitoBean`、`ExcelExportServiceCycle32Test`は既存パターンのMockito unit test）とし、pilot DBへテストデータを新規作成していない。

## テスト結果

- **`.\mvnw.cmd -q -DskipTests compile`**: 成功。`target/classes/application.properties`の`app.version=v1.0.18`とsource側の一致を確認済み。
- **`mvn test`（Docker pilot `db`コンテナへテスト専用Mavenコンテナを`budget-pilot-net`へ参加させ、`SPRING_DATASOURCE_URL/USERNAME/PASSWORD`を明示指定して実行）**: **全92件、失敗0件、エラー0件で成功（exit code 0）**。テストクラス16件。
- **Docker pilot実出力での確認**（`docker compose up -d --build app`で再ビルド・再起動。DB更新・保存POSTなし）:
  - `GET /export`: `value="2-2"`が0件、年度末導線に案内文があることを確認。バージョンバッジ`v1.0.18`確認。
  - `GET /activity/new`: `summary.compensationCost`のhidden inputが0件、`name="summary.compensationCost" min="0"`のvisible inputが存在することを確認。
  - `GET /export/year/setup?scope=all_year`: hidden `yearSetupScope`の値が`all_year`。`scope`未指定時は`filtered`であることを確認。
  - `POST /export/download`(exportType=2-4, projectIds=122 「強化練習」): HTTP 200、正常なxlsx（zip形式、約1.9MB）を取得。
  - `POST /export/download`(exportType=2-4, projectIds=195 「[コピー] 強化練習」): HTTP 302、`/export?error=non_official_name`へredirect。Excel生成が発生していないことを確認。
  - `POST /export/download`(exportType=2-4, projectIds=1〈DB未存在ID〉): 同様に`non_official_name`でredirect（fail-safe: 不明なプロジェクトを許可側に倒さない挙動を確認）。
  - `system_settings`テーブルの`active_user_id`はDB上ですでに設定済み（id=1, 齋藤 和明）だったため、実DBでの「未設定時」の実機確認は行っていない。この経路は`ExportControllerReleaseSafetyCycle36Test`のMockMvcテスト（`download_activeUserNull_...`、`download_activeUserBlankPhone_...`）で検証済み。誤ってDBの`active_user_id`をNULLへ書き換えようとしたが、当該カラムがNOT NULL制約のためUPDATEはエラーで失敗し、DB状態は変更されていないことを確認済み（`system_settings`テーブルの内容が実行前後で同一であることを再確認した）。

## CCクルーセルフレビュー結果

指示書に「CCクルー利用」の明記はなかったが、金額出力に隣接する複数のstop-gate追加（F-3/F-5）とController+Service両方にまたがる変更、かつ既存テストの前提を変更する対応を伴ったため、自主的にCCクルーレビューを実施した。

- 観点1（金額・DB・Excel出力の非干渉）: `ExcelExportService.java`の差分は`preflightOfficialProjectNames`の追加のみで、金額計算・セル書込み・印刷設定・図形処理には触れていないことを確認。
- 観点2（停止ガードの抜け漏れ）: F-3→F-5→既存preflightCapacityの順序が3経路すべてで妥当。2-5/2-6単独出力には掛からない。legacy経路(`ActivityController`)もExcelExportService側の検証で自動的に守られる設計であることを確認。
- 観点3（テスト修正の妥当性）: 選択丸の期待値変更(1→2)について、`書類.xlsx`のdrawing1.xmlを直接展開し、`PROJECT:強化練習`の丸が実在することを確認。実DB利用テストの絞り込みも検証意図を弱めていないことを確認。

**総合判定: 採用**。重大な問題なし。

## commit / version

- `app.version`: `v1.0.18`のまま（指示書どおり、コード変更を伴うがCycle 36中は版番号を変更しない）。
- `target/classes/application.properties`の`app.version=v1.0.18`とsource側の一致を確認済み。
- commit hash: （このファイルのcommit後に追記）

## Dex(P4)への申し送り事項

- Docker pilot DBに既に複製検知テスト用の非正式名データ（id=195, `[コピー] 強化練習`）が存在しており、F-5導入により今後このデータを含む年度末・まとめて出力がすべて停止するようになった。意図した挙動だが、当該テストデータの取り扱い（削除するか、正式名へ戻すか、複製検知機能の再検証データとして残すか）についてご確認をお願いしたい。
- F-3の「未設定時」の実機確認は、pilot DBの`active_user_id`がNOT NULL制約かつ既に設定済みだったため、MockMvcテストでのみ検証している。必要であれば実機での目視確認をお願いしたい（Kazumax確認レベル: 軽い確認を推奨）。
- ZIP作成・版番号変更は、指示書どおりこのCycleでは行っていない。
