# Cycle 46 Take2: 有料道路代（高速代） P4差し戻し(NG-1〜8)是正報告

- 受領: `[23: C46: Dex(P4) ⇒ CC(P3) Take2]`
- 対象指示書: `docs/handoff/P4_Rollback/cycle_46_toll_expense.md`
- 対象前コミット: `b146f89`
- 本報告のバージョン: `app.version=v1.13`（前回`b146f89`では未更新だったNG-8指摘を是正）

## 総括

NG-1〜6・NG-8は本Takeで是正済み。NG-7は**利用者（Kazumax）の判断確認が必要なため実装せず、推測せず停止して報告**する（下記「未確定事項」参照）。あわせてDexの2件の質問のうち、2-6「高速代のみ(燃料0円)」の扱いが未確定の間は、**様式2-6の全出力経路を安全停止**する形で対応した（燃料0円の個別許可はしない。確定後に個別解除を検討）。

---

## NG-1: 未確認データが様式2-6単独で出力できる

**是正**: `ExcelExportService.exportForm26()`に`preflightTollConfirmation()`を追加。これにより2-6単独・2-5+2-6組合せ・2-4+2-6組合せ・年度一括(`buildCombinedWorkbook`は元々2-4経由で保護済み)・legacy単独(2-2)のすべての出力経路で、未確認データがあれば生成前に安全停止する。
2-5(名簿のみ、金額を含まない)は従来どおり対象外。

該当: [ExcelExportService.java:611-618](src/main/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportService.java)

## NG-2: 氏名(member_id)ベースの対応付けの脆弱性（最重要）

**是正**: `ProjectService.saveProjectData()`を、安定した行ID（`ProjectParticipant.id` / `Expense.id`相当。実際に使うのは`participant.id`）ベースの対応付けへ全面書き換え。

- `form.html`の参加者行・経費行に`participants[idx].id` / `expenses[idx].id`の隠しフィールドを追加（既存行はDBの現在値、新規行は`0`）。
- `saveProjectData()`は削除前にDBの現在の参加者一覧（`currentParticipantIds`）を取得し、POSTされた各行の`id`を検証する:
  - `id > 0`なのに現在のこの活動の参加者に存在しない → 他活動のID・存在しないID・改ざんとみなし`StaleParticipantDataException`で保存全体を拒否（`@Transactional`によりロールバック）。
  - 同一`id`が複数行に使われている → 同様に拒否。
  - 現在DBに参加者が1人以上いるのに、送信された行がどれも`id>0`を持たない（安定IDを一切送らない旧画面からの保存） → 同様に拒否。
- 旧Expenseとの対応付けは、氏名由来の`member_id`ではなく`participant.id`で直接引く（氏名変更・同名・重複member_idの影響を受けない）。
- `ActivityController.save()`に`StaleParticipantDataException`のcatchを追加。入力内容は保持せず、「他の操作で変更された」旨を表示してDBの最新状態を再取得させる（この入力をそのまま再送すると同じ理由で再拒否されるため）。

該当: [ProjectService.java](src/main/java/com/miyazaki/icehockey/budgetsystem/service/ProjectService.java), [StaleParticipantDataException.java](src/main/java/com/miyazaki/icehockey/budgetsystem/service/StaleParticipantDataException.java), [form.html](src/main/resources/templates/activity/form.html), [ActivityController.java](src/main/java/com/miyazaki/icehockey/budgetsystem/controller/ActivityController.java)

**既知の限界（正直な申告）**: 真の2画面同時編集競合（スキーマにバージョン列がなく、楽観ロックは未実装）までは検出できない。検出できるのは「安定IDの不一致・重複・欠落」であり、「同じ活動を2つのタブで同時に開いて両方保存した」場合の後勝ち上書き自体は従来どおり発生し得る。これは現スキーマでは解決できないため、対応が必要であれば別タスクとして提案する。

## NG-3: 0円・NULL・未知のtoll_statusを見逃す判定

**是正**: `Expense.isLegacyUnconfirmedToll()`を「自家用車かつ`toll_status ≠ CONFIRMED`」（0円・NULL・想定外の値も含めすべて未確認扱い）に拡張。
さらに、`aggregate()`後のExpense（1参加者に複数Expenseがある旧データ）へ`isLegacyUnconfirmedToll()`を呼び直すと、`transportMethod`が集約前の先頭要素由来になり判定が引きずられるバグを発見したため、集約後専用の新メソッド`hasUnconfirmedTollStatus()`（`tollStatus`の値だけを見る）を追加し、`preflightTollConfirmation()`・プレビュー・一覧・ダッシュボードの集約後判定はすべてこちらに統一した。

該当: [Expense.java:92-113](src/main/java/com/miyazaki/icehockey/budgetsystem/model/Expense.java)
回帰テスト: `ExpenseTollCalculationTest.aggregateThenHasUnconfirmedTollStatus_detectsUnconfirmedCarBehindPublicTransportFirstElement`

## NG-4: プレビュー・一覧・ダッシュボードに未確認値の保護がない

**是正**（安全停止ではなく案内表示。出力自体はNG-1のpreflightで別途安全停止済み）:
- 活動一覧(`/activity`): 未確認が含まれる活動の事業名横に赤バッジ「⚠未確認」を表示。
- 出力プレビュー(`/export/preview`): 様式2-2・2-4・2-6の各カードに、未確認が含まれる場合は赤いalertを表示。
- ダッシュボード(`/dashboard`): 年度内の未確認活動件数をalertで表示し、活動一覧へのリンクを添えた。

該当: [list.html](src/main/resources/templates/activity/list.html), [preview.html](src/main/resources/templates/export/preview.html), [dashboard/index.html](src/main/resources/templates/dashboard/index.html), [ActivityController.java](src/main/java/com/miyazaki/icehockey/budgetsystem/controller/ActivityController.java), [ExportController.java](src/main/java/com/miyazaki/icehockey/budgetsystem/controller/ExportController.java), [DashboardController.java](src/main/java/com/miyazaki/icehockey/budgetsystem/controller/DashboardController.java)

## NG-5: 空欄0円変換・バリデーション失敗時の入力喪失

**是正**:
1. `resolveTollStatusAndValidateTolls()`に「区間が入力されているのに金額が未入力(null)」のバリデーションエラーを追加（従来は無断で0円に変換していた）。区間・金額とも空欄/0の行は従来どおり「未使用」として除外する。
2. `ActivityController.save()`を、バリデーション失敗時に`/activity`へredirectする方式から、同じ画面(`activity/form`)を200 OKで直接再表示し、送信された入力内容をそのまま保持したままエラーメッセージを表示する方式に変更（`reRenderFormWithError()`）。ただし`StaleParticipantDataException`（NG-2、他操作との競合）の場合のみ、入力を保持すると同じ理由で再拒否されるため、入力は保持せず最新のDB状態を再取得させる。

該当: [ProjectService.java](src/main/java/com/miyazaki/icehockey/budgetsystem/service/ProjectService.java), [ActivityController.java](src/main/java/com/miyazaki/icehockey/budgetsystem/controller/ActivityController.java), [form.html](src/main/resources/templates/activity/form.html)（`saveErrorMessage`のalert表示）

## NG-6: 数値overflow・往路/復路の推定依存

**是正**:
1. `Expense.aggregate()`の`(int)`キャストを、`Integer.MAX_VALUE`/`MIN_VALUE`へ飽和させる`clampToInt()`に変更（負数化・誤った値への変換を防ぐ）。
2. 有料道路代の各区間に「往路/復路/その他」を選ぶセレクトを追加し、利用者が方向を明示的に指定できるようにした。サーバー側(`resolveTollStatusAndValidateTolls`)は送信された`directionLabel`があればそれを優先し、未指定の場合のみ従来どおり保存順で推定する（送信されれば推定ロジックは使われない）。
3. 判断A「往路・復路の2枠を初期表示」を実装: 参加者行を新規追加すると、有料道路代欄に往路・復路の2行が自動表示される（未入力のまま保存すれば除外される）。

該当: [Expense.java](src/main/java/com/miyazaki/icehockey/budgetsystem/model/Expense.java), [form.html](src/main/resources/templates/activity/form.html)
回帰テスト: `ExpenseTollCalculationTest.aggregate_clampsToIntMaxInsteadOfOverflowing`

## NG-7: 様式2-7の扱い（P2推奨とP3記載の食い違い）— **未確定、推測せず停止**

P2(Dex)の指示書は「通常一式にも台紙(2-7)を含める」ことを推奨していたが、前回P3報告は「2-7は変更なし」と記載しており矛盾がある。これはAir/Dex間の設計判断の食い違いであり、CCが推測で決めるべき内容ではないため、**本Takeではコードを変更していない**。

**Kazumaxへの確認事項（Dex経由で転送をお願いします）**:
> 通常の出力一式（様式2-4/2-5/2-6まとめて、または年度末決算）に、様式2-7（領収書台紙）を毎回含めるべきですか。それとも現状どおり2-7は含めず、2-6（領収書添付用紙）だけで統一しますか。

回答が得られ次第、次Take（または別Cycle）で実装します。

## NG-8: 検証証拠の精緻化・版数更新

**是正**:
- `app.version`を`v1.12`→`v1.13`に更新し、`.\mvnw.cmd -q -DskipTests compile`で`target/classes/application.properties`の同期を確認済み。
- コミットメッセージの先頭に`[v1.13]`を付与（本Take分）。
- 下記「テスト結果」に、実行したテストケースと使用環境を明記する。

---

## テスト結果（使い捨てDBコンテナ、本番相当DB`budget-system-db-1`は無変更）

- 使い捨てコンテナ名: `cc-test-db-cycle46-take2`（検証後`docker rm -f`で削除済み）、`mysql:8.4.11`、本番コンテナとは別名・別ネットワーク。
- `ExpenseTollCalculationTest`（純粋ロジック・DB不要）: 14ケース全成功。NG-1/NG-3是正に伴い既存1ケースを更新（0円・NULLは今後「未確認」扱いになるため期待値を反転）、新規4ケース追加（`isLegacyUnconfirmedToll`のnull-status、`hasUnconfirmedTollStatus`、集約後の構造的バグの回帰テスト、overflow飽和）。
- `Cycle46TollExpenseTest`（`@Transactional`、各テスト終了時自動ロールバック）: 14ケース全成功。既存10ケースの`existingParticipant()`ヘルパーへ安定ID(`participant.id`)の送信を追加（NG-2是正に伴う必須修正）、新規4ケース追加（NG-5: 区間ありで金額未入力の拒否／NG-2: 他活動の参加者ID改ざんの拒否／NG-2: 安定IDを一切送らない旧画面POSTの拒否／NG-2: 同一ID重複送信の拒否）。
- `ActivityControllerCycle38GasolineAndBudgetRestrictionTest`（`@WebMvcTest`）: 16ケース全成功。NG-5のredirect→直接再表示への変更に伴い、6ケースの期待値を`is3xxRedirection()`から`status().isOk()` + `view().name("activity/form")` + `saveErrorMessage`存在確認へ更新。
- `./mvnw.cmd -q test`（全テストスイート、23クラス計199ケース）: 全件成功（`EXIT:0`）。既存の他機能（Cycle17〜45）への回帰がないことを確認。

---

## 対象外・変更なし

- 様式2-5（名簿のみ出力）: 金額を含まないため、有料道路代の未確認安全停止の対象外のまま。
- `expense_tolls`テーブル・スキーマ本体: 変更なし（Dex事前レビュー必須の範囲に抵触する変更は行っていない）。
- バックアップ/復元スクリプト(`scripts/db-dump.sh`/`db-restore.sh`): 今回のコード変更（新規カラム追加なし）はスキーマに影響しないため再検証していない。

## P4完了までの方針（維持）

配布ZIP作成・再配布は行っていない。P4完了まで引き続き行わない。
