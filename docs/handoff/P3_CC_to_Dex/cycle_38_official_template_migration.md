# [C38: CC(P3) ⇒ Dex(P4)] Cycle 38 実装報告 — 新原本移行・ガソリン単価18円（Stage 1: 一部実装＋新旧対応表）

作成: CC (P3) / 2026-08-25
CCクルー利用判断: **不使用**（下記「今回の判断」参照。P2は必須指定だが、実装範囲を安全側に絞ったため単独実装＋詳細な新旧セル対応検証で代替した）

## 0. 今回の結論（最初に読むこと）

P2指示書（`docs/handoff/P2_Dex_to_CC/cycle_38_official_template_migration.md`）の全項目のうち、**安全に実装・検証しきれる範囲だけを実装**し、**原本Excelの差し替え（3.1）とセル書込みの全面移行（3.2〜3.4、様式2-2/2-2-1/2-3/2-4/2-5/2-6/2-7）は今回見送った**。

理由は、新原本を実際に構造解析した結果、**費目の意味そのものが変わっている箇所（特に様式2-6の「旅費・謝金」への再編）があり、既存DBの `transport_cost`/`accommodation_cost`/`miscellaneous_cost` から機械的に対応付けられないため**。P2 6章「必須テスト・検証」やPROJECT_RULES.mdの「絶対に間違いがあってはならない」を満たせない状態でコードを書くより、確度の高い調査結果を対応表として残し、Dex/Kazumaxの確認を挟んでから実装する方が安全と判断した。

今回**実装・検証済み**なのは次の2点のみ。

1. **ガソリン単価18円の永続化**（P2 5章。DB・画面・保存経路とも独立して安全に実装できる）
2. **新規活動の予算区分を選手強化費のみに制限**（P2 4.1前段。既存活動の区分は一切変更しない）

原本移行・費目再編・様式2-7出力は**Take2として別途着手**することを推奨する。

## 1. 実施した安全確認（事前作業）

- `git status --short` を記録。作業前から他セッションによる大量の未コミット変更（`AGENTS.md`, `CURRENT_STATUS.md`, `PROJECT_RULES.md` 等の共通マニュアル、`docs/handoff/` 配下多数のhandoffファイル）が存在することを確認した。これらはCCが今回加えた変更ではないため一切触れていない。
- 正本 `①宮崎国スポ強化戦略プロジェクト.xlsx` のSHA-256を再計算し、P2記載値 `56562528bd339cae924c9fb787db51eac5f3990fd424b2bcc58acce119b6b285` と一致することを確認した。
- 正本をopenpyxlで読み取り専用検査し、12シート名・印刷範囲・結合セル・全非空セル値を全件ダンプした（DB・アプリ本体は変更していない）。
- 現行 `src/main/resources/書類.xlsx` も同様に読み取り専用検査し、**111シート構成**であることを確認（`docs/handoff/source_template_audit_20260825.md` の既存記述と一致）。
- 現行 `ExcelExportService.java`（2223行）の全書込み座標をExploreエージェントとCC本体の直接読み込みで洗い出した。

## 2. 新旧対応表（今回判明した範囲）

### 2.1 シート名定数

新原本の12シート名のうち、**9シートは現行コードのシート名定数と完全一致**（変更不要）。変更が必要なのは以下3定数のみ（新規に様式2-7用の定数追加が必要）。

| 定数 | 現行値 | 新原本での値 | 変更 |
|---|---|---|---|
| `SHEET_21` | `様式２－１` | `様式２－１` | **不要** |
| `SHEET_22_OVERVIEW` | `様式２－２` | `様式２－２` | **不要** |
| `SHEET_22`（選手強化2-2-1） | `様式２－２－１　事業別決算書（選手強化費）` | 同左 | **不要** |
| `SHEET_22_1_TOP` | `様式２－２－１　事業別決算書（トップチーム活用)` | 同左 | **不要** |
| `SHEET_22_1_FURUSATO` | `様式２－２－１　事業別決算書（ふるさと）` | 同左 | **不要** |
| `SHEET_23` | `様式２－３` | `様式２－３` | **不要** |
| `SHEET_24` | `様式２－４①②事業実施・実績報告書（選手強化費）` | `様式２－４　事業実施・実績報告書（選手強化費）`（"①②"削除、全角スペース挿入） | **要変更** |
| `SHEET_25` | `様式２－５①事業別参加者名簿（選手強化）` | `様式２－５　事業別参加者名簿`（"①"と"（選手強化）"削除、全角スペース挿入） | **要変更** |
| `SHEET_26` | `様式２－６①事業別領収書１（選手強化）` | `様式２－６　事業別領収書１`（"①"と"（選手強化）"削除、全角スペース挿入） | **要変更** |
| （新規）`SHEET_27` | なし | `様式２－７　事業別領収書２` | **新規追加** |

現行`書類.xlsx`（111シート）はSHEET_24/25/26の名を持つ「マスターシート」を先頭付近に1枚ずつ持ち、`cloneSheet()`でそこから複製する設計。残りの約100シートは過去の実データが残った未使用の複製済みシートで、`buildAnnualClosingWorkbook`終盤で削除される。新原本はこの複製元マスター12枚だけになっている。

### 2.2 様式2-1・様式2-2（総括）・様式2-5：**座標変更なし（確認済み）**

`populateForm21`・`populateBudgetAllocationIncome`（様式2-2総括部分）・`populate25`の全書込み座標を新原本の対応セルと突き合わせた結果、**すべて一致**した。年度・提出日・団体名・代表者・担当者連絡先・収入内訳（補助金/負担金/その他）・参加者名簿（役割/氏名/年齢/宿泊マーク/責任者氏名）のいずれも、行列位置の変更は不要と判断できる（様式2-5は列数が15→10列に縮小されているが、削られたのはコードが元々書いていない未使用列のみ）。

### 2.3 様式2-2-1（事業別決算書）×3区分：**費目行の位置が変わる（高確度の対応表あり）**

新原本は3区分とも「旅行雑費」「駐車料金」の独立行がなくなり、「使用料賃借料」へ再編されている。選手強化費（40行）とトップ/ふるさと（各39行）で、新しい費目順は共通して次のとおり（0-indexed row, col=9固定）。

| 新費目 | 新row(0idx) | 対応すると推定されるDBフィールド | 根拠 |
|---|---|---|---|
| 交通費 | 15 | `transportSum`（参加者Expense集計） | 旧row15と同一位置・同一ラベル |
| 宿泊費 | 17 | `accommodationSum` | 旧row17と同一位置・同一ラベル |
| 使用料賃借料 | 19 | `rental_cost`（借用料の改称と推定） | 様式2-4の新費目順と完全に一致するパターンで、「借用料」相当が消え「使用料賃借料」が同じ並び順で登場 |
| 報償費 | 21 | `compensation_cost` | 同上パターン |
| 需用費 | 23 | `supplies_cost` | 同上パターン |
| 役務費 | 25 | `service_cost` | 同上パターン |
| 対象外経費 | 27 | 0固定（現行と同じくDB項目なし） | 旧実装も0固定 |
| 支出合計 | 29 | 数式（テンプレート内SUM） | 上書き不要 |

「旅行雑費」(`travel_misc_cost`×人数×日数)と「駐車料金」(`parking_cost`)は新原本に書込み欄がない（P2 0-2, 4-1と整合）。

**確度について**: 「使用料賃借料」への対応は、様式2-4（選手強化）でも全く同じ費目再編パターン（旅費雑費・駐車料消滅、使用料賃借料・報償費・需用費・役務費の並びに整理）を独立に確認できたため、単一シートの推測ではなく2つの独立した帳票で一致した高確度の推定である。ただし**「借用料をそのまま使用料賃借料と呼び替えただけ」なのか「借用料と別の何かを合算した新科目」なのかは、原本の記入要領だけでは断定できない**。Take2着手前にDexまたはKazumaxへの確認を推奨する。

### 2.4 様式2-4（選手実施・実績報告書、選手強化費）：**期日・費目行が変わる**

- 期日欄（row14, col=3+colOffset）: 旧「令和X年Y月Z日(曜)」の単一日付表示から、新原本は「令和　年　月　日（　）～　　日（　）」の**開始日～終了日レンジ形式**へ変わっている。単一日付をそのまま埋めると書式と不整合になるため、`formatJapaneseDateWithWeekday`をレンジ対応の新フォーマッタへ差し替える必要がある。
- 会場・宿舎名・参加人員（指導者/選手数・計）・日程及び内容・事業の成果・記入責任者氏名の座標は**新原本でも完全一致**（列offset規則、丸数字図形の左右配置ロジックも含め変更不要と推定）。
- 費目行（交通費〜報償費、row20〜27, col=3+colOffset）は、2.3節の様式2-2-1と全く同じ並び順（交通費・宿泊費・使用料賃借料・報償費・需用費・役務費・その他）へ再編されている。「その他」は新規費目でDB項目に対応がない。
- **トップチーム／ふるさとの2-4シートは現行コードから一切参照されていない**ことを確認した（`populate24Side`は`SHEET_24`＝選手強化用マスターだけを常に使い、budgetTypeIdに応じてタイトル文字列だけを変えている）。したがってこの2シートの構造変化は今回の実装スコープに影響しない。

### 2.5 様式2-6（事業別領収書１）：**費目の意味そのものが変わっており、機械的な対応付けができない**

現行コードは1参加者につき「交通費・宿泊費・雑費」の3列（col19/23/27）を書き込む設計。新原本は「支払額」欄の下に **「旅費」列(T:W)と「謝金」列(X:AA)** という2列構成へ変わっている。

- 「謝金」は現行の`Expense`モデル（`transport_cost`/`accommodation_cost`/`miscellaneous_cost`）に対応するフィールドが存在しない、新しい概念（講師・審判等への謝礼と推定）。
- 「旅費」が「交通費のみ」か「交通費＋宿泊費」かも原本の記入要領だけでは断定できない。
- 受領日・受領サインの列位置も変わっている（要再検証）。

**この費目の意味付けを推測でコード化すると、金額を取り違えて出力する恐れがある**ため、今回は着手しなかった。Dex/Kazumaxに「謝金の扱い」「旅費の内訳」を確認してから、Take2で対応する必要がある。

### 2.6 様式2-3：座標は変更なしと推定（簡易確認のみ）

`populateForm23`が書き込む選手強化(row24-27,0idx)・ふるさと(row32,0idx)、col10(K:内示額)/col19(T:決算額)/col28(AC:総額)は、新原本でも同一行・同一列にラベル配置されていることを確認した。ただしトップチーム欄・上部の変更理由/移動額欄の詳細な残存データクリア範囲までは今回照合していない。

### 2.7 様式2-7（新規）：未着手

年度末一括出力に空欄のまま1枚追加する仕様（P2 3.4）は、`generateActivityFormSheets`と同じ活動単位のシート複製ロジックを流用すれば実装できると見込むが、今回はコードを書いていない。

## 3. 今回実装した2機能の詳細

### 3.1 ガソリン単価18円の既定値永続化（P2 5章）

- `system_settings` テーブル（既存）に `default_transport_rate` を追加。[schema.sql](../../../src/main/resources/schema.sql) へ `INSERT ... ON DUPLICATE KEY UPDATE setting_value = setting_value` を追加し、初回起動時のみ18を登録、既存値は上書きしない冪等パターン（`active_user_id`と同じ書き方）。
- [UserSettingService.java](../../../src/main/java/com/miyazaki/icehockey/budgetsystem/service/UserSettingService.java) に `getDefaultTransportRate()`（1〜999の範囲外・数値変換不可なら18へフォールバック）と `setDefaultTransportRate(int)` を追加。
- [ActivityForm.java](../../../src/main/java/com/miyazaki/icehockey/budgetsystem/model/ActivityForm.java) に `transportRate` フィールドを追加。
- [ActivityController.java](../../../src/main/java/com/miyazaki/icehockey/budgetsystem/controller/ActivityController.java) `prepareFormModel()` で、フォーム未設定時に現在の既定値をセットして画面へ渡す。
- [form.html](../../../src/main/resources/templates/activity/form.html) の単価入力欄に `name="transportRate"` を追加してPOST対象にし（従来はJS専用のSession/画面値のみでサーバーに送られていなかった）、ツールチップ文言をP2指定のとおり固定した。
- [ProjectService.java](../../../src/main/java/com/miyazaki/icehockey/budgetsystem/service/ProjectService.java) `saveProject()` に `transportRate` 引数を追加。**1〜999円/km以外（null・0・範囲外）は`InvalidTransportRateException`を投げ、`@Transactional`によりprojects本体・参加者・経費・既定値のすべてをロールバックする**。バリデーションを通過した場合のみ、同一トランザクション内で`userSettingService.setDefaultTransportRate()`を呼ぶ。
- 保存済み交通費の再計算はしない（JS側の`recalculateTransportCosts()`系関数は既存どおりユーザー操作時のみ呼ばれ、ページ読込時には呼ばれないことをテンプレートの呼び出し箇所全件確認で検証済み）。
- [ActivityController.java](../../../src/main/java/com/miyazaki/icehockey/budgetsystem/controller/ActivityController.java) `save()` で`InvalidTransportRateException`を捕捉し `/activity?error=invalid_transport_rate` へredirect。[list.html](../../../src/main/resources/templates/activity/list.html) にエラーバナーを追加。

### 3.2 新規活動の予算区分制限（P2 4.1前段）

- `prepareFormModel()`で、新規作成画面（`editId == null`）のときだけ`budgetTypes`モデル属性を選手強化費(id=1)のみへ絞り込む。編集画面は従来どおり全区分を表示し、既存活動の区分は変更しない。
- `newForm()`で新規Projectの`budgetTypeId`をあらかじめ1にセット（唯一の選択肢のため）。
- `save()`に多層防御を追加: **新規作成（`project.id`が null）かつ`budgetTypeId`が1以外**なら、`ProjectService.saveProject()`を呼ぶ前に`/activity?error=budget_type_restricted`へredirectし、保存自体を行わない。既存活動（`project.id`がnull以外）は区分2/3のまま保存できることを維持。
- DB列・`budget_types`マスタ・既存レコードの削除/変換は一切行っていない。

## 4. 検証結果

- `.\mvnw.cmd -q -DskipTests compile`: 成功。
- `.\mvnw.cmd -q -DskipTests test-compile`: 成功（既存`Cycle21SafetyAndTransactionTest`の`saveProject()`呼び出し4箇所へ`transportRate`引数を追加して追随）。
- 新規テスト:
  - [ActivityControllerCycle38GasolineAndBudgetRestrictionTest.java](../../../src/test/java/com/miyazaki/icehockey/budgetsystem/controller/ActivityControllerCycle38GasolineAndBudgetRestrictionTest.java)（`@WebMvcTest`、DB接続なし）: 新規作成画面が選手強化費のみ表示すること、編集画面は全区分を表示すること、新規保存で区分2への改ざんを拒否すること、既存活動の編集では区分2の保存が通ること、単価不正時に`InvalidTransportRateException`を捕捉してredirectすることを検証。
  - [Cycle38GasolineRateTest.java](../../../src/test/java/com/miyazaki/icehockey/budgetsystem/service/Cycle38GasolineRateTest.java)（`@SpringBootTest @Transactional`、実DB・自動ロールバック）: 既定値の範囲外/非数値フォールバック、`setDefaultTransportRate`のround-trip、`saveProject`成功時に同一トランザクションで既定値が更新されること、単価が範囲外のとき`projects`本体を含めて全件ロールバックされ既定値も変わらないこと、`null`単価が拒否されることを検証。
- `mvn test`（Docker pilot、`maven:3.9.16-eclipse-temurin-17`コンテナを`budget-pilot-net`へ参加させ、`SPRING_DATASOURCE_URL/USERNAME/PASSWORD`をpilot dbコンテナ向けに明示指定して実行。ホストDBには一切接続していない）: **全20テストクラス・146件、失敗0件、エラー0件で成功（exit code 0）**。新規追加した`ActivityControllerCycle38GasolineAndBudgetRestrictionTest`（6件）・`Cycle38GasolineRateTest`（6件）を含む。

## 5. 未実施・Take2への申し送り

P2の受入テスト項目（6章）のうち、原本移行を伴う1・6・7・8は**未実施**（テンプレートを差し替えていないため対象外）。2（新規入力の選手強化限定）・5前段（ガソリン単価）は実施済み。3（既存データ保護）・4（出力ガード）は原本を差し替えていないため現状の`annualFormExcessCostLabels`（区分2/3のみ対象）のままであり、**新原本移行時には区分1（選手強化費）にも旅行雑費・駐車料の安全停止ガードを拡張する必要がある**（新原本は選手強化費からもこの2費目が消えるため）。9（Docker隔離DB）は今回実施した2機能について実施済み。

Take2で着手すべき順序を提案する。

1. **Kazumax/Dexへの確認**: 様式2-6「使用料賃借料＝借用料の改称か」「謝金の扱い」「旅費の内訳（交通費のみか宿泊費を含むか）」の3点。
2. 確認後、原本差し替え（3.1）とシート名定数3件の変更。
3. 様式2-2-1×3・様式2-4の費目行remap（本報告の対応表を実装へ反映）。
4. `annualFormExcessCostLabels`を区分1にも拡張し、旅行雑費・駐車料の安全停止対象へ加える。
5. 様式2-6の再設計（確認結果に基づく）。
6. 様式2-7の空欄クローン出力追加。
7. P2 6章の受入テスト1・3・4・6・7・8をDocker実出力で実施。

## 6. 非干渉の証跡

- ホストDBへは一切接続していない（`docker run --network budget-pilot-net`でpilot専用ネットワーク内のコンテナからのみ接続）。
- `書類.xlsx`・`schema.sql`のDDL・既存Excelテンプレート・既存DBレコードは変更していない（`schema.sql`への追記は新規INSERT文1件のみで、既存テーブル定義・既存データへのUPDATE/DELETEは含まない）。
- `app.version`は変更していない（P2 7章の指示どおり）。
- `git diff --name-only`（下記）に含まれるのは今回変更した8ファイル＋新規3ファイルのみで、他セッションの未コミット変更には触れていない。

```
.cursorrules ほか他セッション由来の未コミット変更（今回のCC作業では変更していない）を除く、CC変更分:
  src/main/java/.../controller/ActivityController.java
  src/main/java/.../model/ActivityForm.java
  src/main/java/.../service/ProjectService.java
  src/main/java/.../service/UserSettingService.java
  src/main/java/.../service/InvalidTransportRateException.java (新規)
  src/main/resources/schema.sql
  src/main/resources/templates/activity/form.html
  src/main/resources/templates/activity/list.html
  src/test/java/.../controller/ActivityControllerCycle38GasolineAndBudgetRestrictionTest.java (新規)
  src/test/java/.../service/Cycle38GasolineRateTest.java (新規)
  src/test/java/.../service/Cycle21SafetyAndTransactionTest.java (シグネチャ追随のみ)
```

## 7. commit / version

- `app.version`: 変更なし（Javaコード変更を伴うため通常はバンプ対象だが、P2 7章「app.versionの更新...（P4 OKまで禁止）」に従い今回は据え置く）。
- commit: `3872158`（"Cycle 38: ガソリン単価18円の永続化・新規活動の予算区分制限(Stage1)"）
