# Cycle 31: 予算管理の入力性・初見導線の改善 — P3実装報告

[C1: CC(P3) ⇒ Dex(P4)]

`docs/handoff/P1_Air_Blueprint/cycle_31_budget_ui_fixes.md` の指示どおり、採用3点のUI修正のみを実施した。金額のバックエンド処理・DB・Excel出力・活動入力画面の数値操作には一切触れていない。

## 変更内容

対象は次の4ファイルのみ（Java/Mapper/schema.sql/Excelテンプレートは無変更）。

1. **`src/main/resources/static/css/style.css`**
   - `.budget-amount-input`クラスに対し、`::-webkit-outer/inner-spin-button`非表示（Chrome/Safari/Edge）と`-moz-appearance: textfield`（Firefox）を追加。既存クラスへの上乗せではなく新規クラスのため、活動入力画面の`.cost-input`等には影響しない。
2. **`src/main/resources/templates/budget_allocations/index.html`**
   - 実ファイル名は指示書記載の`budget/index.html`ではなく`budget_allocations/index.html`（既存の実装構成に合わせて対応）。
   - 内示額（`allocatedAmounts`）1欄・負担金（`burdenCharges`）3欄・その他（`otherIncomes`）3欄、計7つの`<input type="number">`へ`budget-amount-input`クラスと`inputmode="numeric"`を追加。`type="number"`・`min="0"`・`step="1"`とサーバー側検証は変更なし。
   - 空状態メッセージ（`rows`が0件の場合）に、「先に、使う補助金区分・種別を選んだ活動を1件登録すると、予算管理に入力欄が現れます。その後に内示額を入力します。」を追記し、`/activity/new`への「活動を登録する」ボタン（`btn btn-primary`）と「登録後、予算管理へ戻って内示額を入力します。」の注記を追加。
3. **`src/main/resources/templates/guide/index.html`**
   - 5ステップカードの②を「名簿と予算準備」→「名簿を準備する」に変更（③活動入力より先に予算入力が必要という誤解を解消）。
   - 詳細解説②のカードヘッダーを「② 名簿と予算を準備する」→「② 名簿を準備する」に変更し、本文から予算管理への言及を分離。予算管理の内示額入力欄は活動を1件登録した後に現れる旨を💡注記として追加し、③で先に活動登録することを明記。
   - ③活動入力カードの文言・DB仕様・保存フローは変更していない。
4. **`src/main/resources/application.properties`**
   - `app.version`: `v1.0.6` → `v1.0.7`

## 受入テスト結果（Docker pilot、`http://localhost:18080`）

| 確認項目 | 結果 |
|---|---|
| 予算画面の金額7欄すべてに`budget-amount-input`クラスと`inputmode="numeric"`が付与されている（`/budget-allocations?year=2026`、既存データありの実画面でDOM確認） | OK（7件） |
| 活動未登録の年度（`?year=2099`）で空状態メッセージ・「先に活動を1件登録」の案内・「活動を登録する」ボタンが表示され、`/activity/new`へ正常遷移する | OK |
| 使い方ガイド（`/guide`）で②「名簿を準備する」・③「活動を入力する」の順序が矛盾なく表示され、②本文に予算管理の入力欄が現れる条件が明記されている | OK |
| 1280px幅・360px幅（データあり年度・データなし年度の両方）で`document.body.scrollWidth`が`window.innerWidth`を超えない（横はみ出しなし） | OK |
| `/activity/new`の支出金額入力（`.cost-input`、9件）に`budget-amount-input`クラス・`inputmode`属性が付与されていないことを確認（CSS・inputmode変更が活動入力画面へ波及していない） | OK |

すべてDocker pilot上で`javascript_tool`による`getBoundingClientRect`/`getComputedStyle`/DOM属性の実測で確認した（Browser paneのスクリーンショット合成は前サイクルと同様に不安定なため、数値・属性検証で代替）。

## `git diff --name-only`

- `src/main/resources/static/css/style.css`
- `src/main/resources/templates/budget_allocations/index.html`
- `src/main/resources/templates/guide/index.html`
- `src/main/resources/application.properties`
- （加えて本報告書と`CURRENT_STATUS.md`）

Java/Mapper/schema.sql/Excelテンプレートへの変更は0件。

## compile / version

- `.\mvnw.cmd -q -DskipTests compile` 成功。
- `target/classes/application.properties` の `app.version=v1.0.7` を確認し、source側と一致。

## Docker pilot

- 既存の稼働中pilotコンテナに対し、`docker compose up -d --build app` でアプリだけ再ビルド・再起動して検証した。DBコンテナ・volumeは変更していない。

## 未確認事項

- 実ブラウザでのスクリーンショット目視は取得できず、DOM実測での検証に留まる。視覚的な最終確認はDex/Kazumaxでの目視を推奨する。
- Blueprintに記載の対象ファイルパス`budget/index.html`は実際には存在せず、既存実装の`budget_allocations/index.html`が対応ファイルと判断して実装した（構造・要素は指示内容と一致）。

## commit

- （このファイル保存後にcommit予定。commit hashは次のP3報告更新で追記する。）
