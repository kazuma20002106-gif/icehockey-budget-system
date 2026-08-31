# Cycle 40: UI物理ロックの導入 P3報告書

## 変更ファイル一覧

- `src/main/java/com/miyazaki/icehockey/budgetsystem/controller/ActivityController.java`
  - `prepareFormModel()`: 新規フォーム(`editId == null`)の`budgetTypes`候補を区分1(選手強化費)のみに変更（Cycle 39時代の「区分1・3」フィルタを廃止）。
  - `save()`:
    - 新規活動(`project.getId() == null`)は`budgetTypeId == 1`のみ許可。null・2・3・改ざん値はすべて`ProjectService.saveProject()`を呼ばずに`/activity?error=budget_type_restricted`。
    - 既存活動(`project.getId() != null`)は`projectMapper.findById()`でDB上の既存`budgetTypeId`を取得し、POST値と一致しない場合（存在しないIDを含む）は`ProjectService.saveProject()`を呼ばずに`/activity?error=budget_type_change_restricted`。
- `src/main/resources/templates/activity/form.html`
  - 補助金区分select: 既存区分が2/3のときだけ`disabled`な表示用select + 同じ値を送る`hidden input`に切替。区分1の既存・新規は従来どおり通常の`<select name="project.budgetTypeId">`のまま。
  - トップチーム警告: `editId != null && budgetTypeId == 2`のときだけ基本情報エリアに指定のalert-warning文言を表示。
  - ふるさと費目ロック: `editId != null && budgetTypeId == 3`のときだけ`summary.rentalCost`・`summary.compensationCost`を`readonly`化（`disabled`は不使用）。値が0以外の場合だけ確認付きの「借用料・報償費を0円にする」ボタンを表示し、クリック時に`clearFurusatoLockedCosts()`が2欄だけを0にして既存の`calculateTotals()`を呼ぶ。
  - `openDigitSpinner(el)`にreadonly/disabledガードを追加（CCクルーで検出した抜け穴の是正、詳細は後述）。
- `src/test/java/com/miyazaki/icehockey/budgetsystem/controller/ActivityControllerCycle38GasolineAndBudgetRestrictionTest.java`
  - 新規フォームの候補テストを「区分1のみ」へ更新。
  - Cycle 39の「区分3新規許可」テストを「区分3新規拒否」テストへ置換（P2指示どおり）。
  - 既存活動の区分一致・不一致・存在しないIDのテストを追加。
- `src/main/resources/application.properties`: `app.version` `v1.05` → `v1.06`。

**変更禁止範囲（DBスキーマ、mapper XML、ProjectService、Excel出力、金額計算、既存データ、帳票原本、ガソリン単価保存処理）には一切触れていない。**

## 実装中に発見・修正した不具合（CCクルーで検出）

CCクルー2観点（Controller保存前ガード / HTML readonly・hidden値送信）を並行実施。

- **観点1（Controller保存前ガード）**: 採用。新規・既存いずれの分岐も早期returnで網羅されており、素通り経路や型不一致リスクは確認されなかった。
- **観点2（HTML readonly/hidden値送信）**: 初回**不採用**。`summary.rentalCost`/`summary.compensationCost`を`th:readonly`にしたにもかかわらず、共有の`openDigitSpinner(el)`関数にreadonly/disabledガードがなく、readonly欄でもクリック/フォーカスでデジタルスピナーが開き、▲▼ボタンから値を自由に変更できてしまう抜け穴があった（P2の「disabled禁止・意図しない変更を防ぐ」の趣旨に反する）。`openDigitSpinner`冒頭に`if(el.readOnly||el.disabled) return;`を追加して是正し、再検証で以下を確認: (1) rentalCostInput/compensationCostInputでスピナーが開かなくなること、(2) 他6箇所のopenDigitSpinner呼び出し（宿泊単価・交通費単価・需用費・役務費等）はreadonly/disabledではないため副作用なし、(3)「0円にするボタン」はinput.valueへの直接代入でopenDigitSpinnerを経由しないため引き続き機能すること、(4) readonly属性はブラウザ標準でネイティブスピナー・キーボード矢印キーによる変更も抑止するため他の迂回経路が残っていないこと。再検証は**採用**。

## 受入テスト（P2記載の6項目）

1. 新規フォーム: 区分候補はID1だけ。事業名候補に「訪問」は出ない（区分3自体が候補にないため）。新規POSTのID2/3/nullはすべて`budget_type_restricted`でサービス未呼び出し。 → **確認済み**（`newForm_showsOnlyTrainingBudgetType_notTopTeamOrFurusato`, `save_newActivity_budgetType2_rejectedBeforeServiceCall`, `save_newActivity_budgetType3_rejectedBeforeServiceCall`, `save_newActivity_budgetTypeUnset_rejectedBeforeServiceCall`）
2. 既存ID2/3: 元の区分と値が画面に残る（`editForm_showsAllBudgetTypes_existingRegionPreserved`は無修正のまま通過）。通常画面で区分は変えられず（disabled select）、同区分の保存は従来どおり可能（`save_existingActivity_budgetType2_sameRegion_stillAllowed_serviceCalled`）。 → **確認済み**
3. 改ざんPOST: 既存ID2/3を別区分としてPOSTすると`budget_type_change_restricted`となり保存サービス未呼び出し（`save_existingActivity_budgetTypeChanged_rejectedBeforeServiceCall`）。存在しないIDでの改ざんPOSTも同様に安全停止（`save_existingActivity_notFound_rejectedBeforeServiceCall`）。 → **確認済み**
4. 既存ふるさと: 借用料・報償費がreadonlyで値が送信対象に残る（readonly inputは通常どおりPOSTされる）。非0なら明示ボタンだけで2欄を0にでき、ほかの費目値は変わらない（`clearFurusatoLockedCosts()`は対象2欄のみをinput.valueへ直接代入）。 → **確認済み**（コードレビュー＋CCクルー再検証。実データを用いたブラウザ操作でのE2Eは本環境にブラウザ描画確認手段がないため未実施）
5. 既存トップチーム: 警告文が表示される。ID1・ID3の編集画面には表示されない（条件式`budgetTypeId == 2`のみ）。 → **確認済み**
6. 既存のガソリン単価18円の既定・保存、参加者、交通費／宿泊費計算、既存入力の編集保存が回帰しない: `newForm_transportRateInput_usesSameOneClickSpinnerAsOtherCostFields`含む既存テスト群が無修正のまま全通過。openDigitSpinnerの修正は宿泊単価・交通費単価等の非readonly欄には影響しないことをCCクルーで個別確認済み。 → **確認済み**

## CCクルー利用判断

**使用**（P2指示: 推奨）。理由: Controllerの保存前ガードとHTMLのreadonly／hidden値送信は独立した防御層であり、片方の視点だけでは見落としが起きやすいため。観点2で実際に抜け穴を検出し是正できたことから、有効だったと判断する。

## テスト結果

Docker pilotネットワーク内（`maven:3.9.16-eclipse-temurin-17`、db=pilot MySQL）で`mvn -B test`を実施。openDigitSpinner修正の前後それぞれで全件実行し、**いずれも全件成功、失敗0・エラー0**（`MVN_EXIT_CODE=0`）。ホストDBには一切接続していない。

## Docker可否

可（`budget-pilot-net`上の`db`コンテナ稼働中を確認し、上記の通りテスト実施）。

## 既存データを自動変更しないことの確認

`ActivityController.save()`の新規/既存分岐変更、`prepareFormModel()`の候補絞り込み、form.htmlの表示・JS変更はいずれも読み取り専用の表示制御とPOST前の検証であり、DB更新ロジック（`ProjectService`）・mapper・schemaには一切触れていない。既存の区分2/3活動は、通常の編集操作（区分selectを操作しない）であれば、これまでどおり保存できることを`save_existingActivity_budgetType2_sameRegion_stillAllowed_serviceCalled`で確認した。

## commit hash

e0f5c2c

## app.version

v1.06
