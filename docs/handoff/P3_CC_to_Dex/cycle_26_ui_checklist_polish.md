# Cycle 26 UI改善 P3実装・検証報告

[C1: CC(P3) ⇒ Dex(P4)]

`docs/handoff/P1_Air_Blueprint/cycle_26_ui_checklist_blueprint.md` の指示どおり、危険領域（Java・DB・Excel・Docker設定）には一切触れず、HTML/JSのみを修正した。

## 1. 入力画面 (`src/main/resources/templates/activity/form.html`)

### ① 旅費合計行のズレ修正
`tfoot`の「旅費合計」行に空の`<td></td>`を1つ追加し、`totalTransport`/`totalAccommodation`のセル位置を「距離(km)」列を挟んで正しい列（交通費(円)・宿泊費(円)）の下へずらした。

### ② 宿泊費単価入力欄へスピナー追加
`id="accommodationRate"`へ`onclick="openDigitSpinner(this)" onfocus="openDigitSpinner(this)"`を追加。

**Blueprint記載どおりの実装では動作しない不具合をブラウザ実機検証で発見・修正した**: このページのクリック外自動クローズ処理（`document.addEventListener('click', ...)`）は`cost-input`クラスを持つ要素だけをクローズ対象から除外する作りになっており、`accommodationRate`にこのクラスがないと、クリックでスピナーが開いた直後に同一クリックイベントのバブリングで即座に閉じてしまう（一瞬フラッシュして消える）。既存の他スピナー対象欄（借用料・需用費・役務費・駐車料金・交通費）と同じ`cost-input`クラスを付与して解消した。このクラスはJS側では上記クローズ判定にのみ使われており、金額集計ロジック（`calculateTotals()`等）には影響しない（`grep`で使用箇所を全件確認済み）。

### ③ 宿泊費が「反映されない」と誤解される問題
Blueprint案Aのとおり、`accommodationNights`の初期値を`0`→`1`に変更（`value`属性・`th:value`のフォールバック値の両方）。

## 2. 出力画面 (`src/main/resources/templates/export/index.html`)

未印刷フィルタ表示を、Blueprint記載の`alert alert-warning`＋「すべての活動を表示する」解除ボタン付きデザインへ置き換えた。

## 3. バージョン

`app.version`: `v1.0` → `v1.0.1`（HTML/JS変更のためコード変更扱い、PROJECT_RULES §5に従い更新）。
`.\mvnw.cmd -q -DskipTests compile`実行後、`target/classes/application.properties`のバージョン一致を確認済み。

## 4. Docker実機検証

開発用ボリューム`budget-pilot-db-data`が、直前に完了・P4承認済みの配布ZIP検証（プロジェクト名`v10`）で使った認証情報のまま残っており、本リポジトリの実開発用`.env`と一致せず`db`コンテナが`unhealthy`になっていた。監査（`docker ps -a --filter volume=...`、`docker ps -a`）で他案件のコンテナ・データが一切紐づいていないことを確認したうえで、Kazumaxへその場で確認を取り、承認を得てからボリュームを削除し、開発用として作り直した（配布ZIP検証は既に完了・承認済みのため実データへの影響なし）。

再構築後、`db`・`app`とも`Healthy`。ブラウザ実機で以下を確認：

| 確認項目 | 結果 |
|---|---|
| `app.version`表示 (`v1.0.1`) | navbar-brandに正しく表示 |
| 旅費合計行の列ズレ | 解消（距離/交通費/宿泊費の下に正しく並ぶ） |
| 宿泊費単価スピナー | クリックで開き、閉じない（`cost-input`クラス追加で修正済み） |
| 宿泊費自動計算 | 単価5,000円×初期泊数1泊（チェックON）＝5,000円で正しく連動 |
| `/export`未印刷フィルタ警告 | `alert-warning`＋「すべての活動を表示する」ボタンが正しく表示 |
| 画面崩れ | なし |

検証後、`docker compose down`でコンテナ・ネットワークを停止済み。ホストDB・実データには一切触れていない。

## 5. 差分範囲

- `src/main/resources/templates/activity/form.html`
- `src/main/resources/templates/export/index.html`
- `src/main/resources/application.properties`（バージョンのみ）

`ExcelExportService.java`等のバックエンド・DBスキーマ・Mapperは一切変更していない。

## 6. commit

- commit hash: `3266309`
