# [C38: CC(P3) ⇒ Dex(P4) Take2] Cycle 38 Take2実装報告 — P4差し戻しNG-1〜4対応

作成: CC (P3) / 2026-08-25
対象: `docs/handoff/P4_Rollback/cycle_38_official_template_migration.md` の差し戻し（Take1 commit `3872158`）
CCクルー利用判断: **使用**（P2必須指定・P4 NG-4指摘のとおり、下記3観点で並行実施）

## 0. 結論

P4差し戻しのNG-1〜NG-4をすべて修正した。CCクルーによる3観点セルフレビューのうち1件（交通費単価）で**Take1の実装に含まれていた既存の重大バグ**（編集画面を開いただけで保存済み交通費が現在の単価設定で再計算・上書きされる）を新たに検出し、あわせて修正した。原本移行本体（Excel差し替え・セル書込み移行）は、Take2でも**引き続き未着手**である。Kazumax確定仕様（本レポート4章）を受けて実装方針は固まったが、着手はTake3以降とする。

## 1. NG-1: 新規活動の予算区分「空欄」POSTの拒否

**修正**: [ActivityController.java:162](../../../src/main/java/com/miyazaki/icehockey/budgetsystem/controller/ActivityController.java)

```java
if (project.getId() == null && !Integer.valueOf(1).equals(project.getBudgetTypeId())) {
    return "redirect:/activity?error=budget_type_restricted";
}
```

`budgetTypeId != null && budgetTypeId != 1`（nullをすり抜けさせる）から、`!Integer.valueOf(1).equals(budgetTypeId)`（1のみ許可、null/2/3/その他はすべて拒否）へ変更した。`Project.budgetTypeId`は`Integer`型のため、nullに対しても`equals()`呼び出し側がnullでなければNPEは発生しない（`Integer.valueOf(1)`側のequalsを呼ぶ形で安全）。

テストは[ActivityControllerCycle38GasolineAndBudgetRestrictionTest.java](../../../src/test/java/com/miyazaki/icehockey/budgetsystem/controller/ActivityControllerCycle38GasolineAndBudgetRestrictionTest.java)で、旧「unsetを許可する」テスト(`save_newActivity_budgetTypeUnset_notBlockedByRestriction_stillCallsService`)を**拒否期待へ訂正**（`save_newActivity_budgetTypeUnset_rejectedBeforeServiceCall`）し、区分3拒否・区分1許可のテストも追加した。

## 2. NG-2: 交通費単価のワンクリック操作、および追加検出した再計算バグ

### 2.1 ワンクリック操作への統一（指摘どおりの修正）

[form.html:212-214](../../../src/main/resources/templates/activity/form.html) の`transportRate`入力欄に、既存の金額欄と同じ`cost-input`クラス・`onclick="openDigitSpinner(this)"`・`onfocus="openDigitSpinner(this)"`を追加した。また`spinDigit()`関数（同ファイル）に、スピナー操作時`transportRate`が`recalculateTransportCosts()`を呼ぶ分岐を追加した（従来は`accommodationRate`専用分岐のみで、`transportRate`はフォールバックの`calculateTotals()`にしか到達しなかった）。

### 2.2 CCクルーBが検出した既存バグ（Take1から存在。今回修正）

CCクルーBのレビューで、**編集画面の初期表示だけで保存済み交通費が上書きされる不具合**を検出した。

- 原因: `form.html`初期化IIFE内の`syncAllDistanceLocks()`が、ページ読込時に無条件で`calculateTransportCostForRow(row)`を呼び、自家用車の行の`transportCost`欄を「距離×現在の`transportRate`欄の値」で**上書き**していた。
- 影響: Take1以前は単価が`17`のハードコード固定だったため実害が出にくかったが、Take1でDB永続化・値変更が可能になったことで、**過去に別の単価で保存された活動を編集画面で開くだけで、表示上の交通費が現在の既定単価に基づく値へ書き換わる**（保存すれば実際に上書き保存されてしまう）状態になっていた。これはツールチップの「すでに保存した活動の交通費は変わりません」と直接矛盾する。
- 修正: [form.html](../../../src/main/resources/templates/activity/form.html)の`syncDistanceLock(row, recalc)`/`syncAllDistanceLocks(recalc)`に`recalc`引数を追加し、`recalc===false`のときは距離欄の有効/無効切替のみ行い交通費は上書きしない。初期化IIFEからの呼び出しを`syncAllDistanceLocks(false)`へ変更した。ユーザーが交通手段を明示的に変更したとき（`onchange="syncDistanceLock(this.closest('.expense-row'))"`）や行追加時は、従来どおり`recalc`省略（=true相当）で再計算される。
- **検証方法の限界**: この修正はクライアントサイドJSの実行順序に関するものであり、既存のテストスイート（JUnit/MockMvc）はブラウザを起動しないためJS実行結果を直接検証できない。コード読解による構造的検証（初期化パスに`recalc=false`が渡り、値上書き分岐に到達しないこと）で確認した。ブラウザでの実機確認をKazumax確認事項として申し送る（6章）。

## 3. NG-3: 版番号

- `src/main/resources/application.properties`の`app.version`を`v1.00`→`v1.01`へ更新した。
- `.\mvnw.cmd -q -DskipTests compile`実行後、`target/classes/application.properties`も`v1.01`で一致することを確認した。
- P2指示書にあった「P4 OKまで版番号更新禁止」は、P4差し戻しの指示（NG-3）により**不採用**とし、プロジェクト規約（`docs/PROJECT_RULES.md`）どおり通常のコード変更時バンプへ戻した。
- Take2のコミット件名は`[v1.01]`プレフィックスを使用する。

## 4. NG-4: CCクルー3観点セルフレビュー

P4指定の3観点で並行レビューを実施した。

| 観点 | 担当 | 判断 | 概要 |
|---|---|---|---|
| 1. null/改ざんPOSTとトランザクション・既存データ非変更 | CCクルーA | **採用**（指摘なし） | NG-1修正後の条件式がnull/0/2/3/999いずれも確実に拒否し、Service呼び出し前に評価されること、既存活動編集は防御対象外であることをコードとテストで確認。`ProjectService.saveProject()`の単価範囲外時ロールバックも再確認。 |
| 2. 交通費単価の画面操作・既定値永続化・既存金額非再計算 | CCクルーB | **不採用**→修正後は解消 | 2.2節のとおり、編集画面初期表示時の交通費上書きバグを検出。修正後は指摘なし。既定値フォールバック（範囲外・非数値→18）、ワンクリック操作は問題なしと確認済み。 |
| 3. 新原本移行を未回答のまま開始していないこと、および変更差分範囲 | CCクルーC | **採用**（指摘なし） | `書類.xlsx`・`ExcelExportService.java`は無変更。直近コミットは本Cycleの対象範囲（ガソリン単価・予算区分制限・関連テスト）のみで、`schema.sql`のDDLや`mapper/*.xml`への変更もないことを確認。 |

CCクルーBの指摘は2.2節のとおりTake2内で修正済み。3観点とも最終的に「採用（問題なし）」の状態でTake2を確定した。

## 5. Kazumax確定仕様の反映状況（原本移行は依然未着手）

P4差し戻し文書に記録されたKazumax確定仕様（様式2-6「旅費」＝交通費のみ、「謝金」は入力欄なし・出力後Excelへ手入力、「使用料賃借料」＝借用料に対応、旅行雑費・駐車料は新書式対象外で安全停止維持）を確認した。**この確定仕様により実装方針の不確実性は解消されたが、原本移行本体（Excel差し替え・全帳票のセル書込み移行）はTake2でも着手していない**。CCクルーCがこの点を確認済み（4章）。

原本移行は、確定仕様を反映した新旧セル対応表の最終化（特に「借用料と使用料賃借料の間に二重計上がないことの確認」）と、様式2-2-1×3・様式2-4の費目行remap・annualFormExcessCostLabelsの区分1拡張・様式2-6再設計・様式2-7追加を一括で行う必要があり、実装規模が大きいため、Take2の安全な差分範囲（NG-1〜4修正）とは別のTakeとして着手することを提案する（Take1のP3報告5章に記載した順序をそのまま踏襲）。

## 6. 検証結果

- `.\mvnw.cmd -q -DskipTests compile`: 成功。
- `.\mvnw.cmd -q -DskipTests test-compile`: 成功。
- `mvn test`（Docker pilot、`maven:3.9.16-eclipse-temurin-17`コンテナを`budget-pilot-net`へ参加させ実行。ホストDB非接続）: **全20テストクラス・149件、失敗0件、エラー0件で成功（exit code 0）**。`ActivityControllerCycle38GasolineAndBudgetRestrictionTest`は9件（Take1の6件＋NG-1修正に伴う3件）に増加。
- `target/classes/application.properties`の`app.version=v1.01`が`src/main/resources/application.properties`と一致することを確認。

## 7. Kazumaxへの申し送り（実機確認事項）

- 2.2節の交通費再計算バグ修正は、JS実行順序のコード読解による構造検証にとどまる。Docker pilotで実際にブラウザから「単価Aで保存済みの自家用車利用の活動」を編集画面で開き、保存前に交通費欄の表示金額が変わらないことを一度確認いただきたい（Kazumax確認レベル: 軽い確認）。

## 8. 変更ファイル一覧

Take1からの追加差分:

```
src/main/java/.../controller/ActivityController.java (NG-1修正)
src/main/resources/application.properties (NG-3: v1.00→v1.01)
src/main/resources/templates/activity/form.html (NG-2: スピナー統一＋再計算バグ修正)
src/test/java/.../controller/ActivityControllerCycle38GasolineAndBudgetRestrictionTest.java (NG-1テスト訂正・追加、NG-2スピナーテスト追加)
docs/handoff/P3_CC_to_Dex/cycle_38_official_template_migration_take2.md (新規、本報告)
```

## 9. commit / version

- `app.version`: `v1.01`（NG-3対応）。
- commit: `e28f2e5`（"[v1.01] Cycle 38 Take2: P4差し戻しNG-1〜4対応"）
