# Cycle 40 Take2: UI物理ロックの導入 P3報告書

P4差し戻し（`docs/handoff/P4_Rollback/cycle_40_ui_physical_lock.md`）のNG-1・NG-2、2件を是正した報告。**実装済みのController・form.htmlの機能は作り直しておらず、テスト追加のみ**（P4指示どおり）。DB・mapper・ProjectService・Excel・帳票・金額計算・既存データには一切触れていない。`app.version`はv1.06のまま据え置き（P4指示: テストと報告書だけのTake2では再度上げない）。

## NG-1: 既存ふるさとの「同一区分なら保存可」テストを追加

`ActivityControllerCycle38GasolineAndBudgetRestrictionTest.save_existingActivity_budgetType3_sameRegion_stillAllowed_serviceCalled`（新規）

- `project.id=7`・DB側`projectMapper.findById(7)`が`budgetTypeId=3`の既存活動を返すようモックし、`project.budgetTypeId=3`（画面のhidden input経由で送信される値と同じ）でPOST。
- `ProjectService.saveProject()`が呼ばれることを確認。既存のID2向けテスト（`save_existingActivity_budgetType2_sameRegion_stillAllowed_serviceCalled`）は無修正のまま維持。

## NG-2: UIロックの実レンダリング検証テストを追加

`GET /activity/{id}/edit`を`MockMvc`で実レンダリングし、レスポンスHTML文字列から対象タグだけを正規表現で抜き出して検証する4テストを追加した（`extractTagById`/`extractHiddenInputsByName`ヘルパーで属性順に依存しない部分一致検査とし、`readonly`と`disabled`の取り違えを確実に検出できる形にした）。

1. `editForm_existingFurusatoWithLockedCosts_rendersReadonlyHiddenInputAndClearButton`（ID3・借用料500円/報償費0円）
   - `<input type="hidden" name="project.budgetTypeId" ... value="3">`がちょうど1個出ることを確認。
   - `#budgetTypeSelect`が`disabled`を持ち、`name="project.budgetTypeId"`を**持たない**（POSTされない）ことを確認。
   - `#rentalCostInput`・`#compensationCostInput`がともに`readonly`を持ち、`disabled`を**持たない**ことを確認。
   - ふるさと向け説明文・「借用料・報償費を0円にする」ボタンが出ること、トップチーム警告が出ないことを確認。
2. `editForm_existingFurusatoWithZeroCosts_showsExplanationWithoutClearButton`（ID3・両費目0円）
   - 説明文は出るが、0円化ボタンは出ないことを確認。
3. `editForm_existingTopTeam_rendersHiddenInputAndWarningNotReadonlyOrClearButton`（ID2）
   - hidden input(`value="2"`)・disabled select・指定のトップチーム警告文が出ることを確認。
   - ふるさと固有の`readonly`・0円化ボタン・説明文がID2には出ないことも確認（取り違え防止の逆方向確認）。
4. `editForm_existingTraining_showsNoWarningNoReadonlyNoClearButton_selectRemainsEditable`（ID1）
   - `#budgetTypeSelect`が`name="project.budgetTypeId"`を持つ通常のselectのままで`disabled`ではないこと、hidden inputが出ないこと（区分1はロック対象外で従来どおり編集可能）を確認。
   - トップチーム警告・ふるさと説明文・0円化ボタン・`readonly`のいずれも出ないことを確認。

## テスト結果

1. `ActivityControllerCycle38GasolineAndBudgetRestrictionTest`単体（DB接続なし、`@WebMvcTest`）: **16件全て成功**（Take1の11件＋Take2で追加した5件）。
2. Docker pilotネットワーク内（`maven:3.9.16-eclipse-temurin-17`、db=pilot MySQL）で`mvn -B test`（プロジェクト全体）: **全件成功、失敗0・エラー0**（`MVN_EXIT_CODE=0`）。ホストDBには一切接続していない。
3. `.\mvnw.cmd -q -DskipTests compile`を実行し、`target/classes/application.properties`の`app.version`が`v1.06`のまま（据え置き）であることを確認。

## Docker可否

可（`budget-pilot-net`上の`db`コンテナ稼働中を確認し、上記の通りテスト実施）。

## commit hash

80ec563

## app.version

v1.06（変更なし。理由: テストと報告書のみのTake2のため）
