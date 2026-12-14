# [12: C45: CC(P3) ⇒ Dex(P4) Take7] P3報告

対象handoff: `docs/handoff/P2_Dex_to_CC/cycle_45_route_distance_recall_take7.md`（通番11）
受領通番: 11
commit: `21f9e1d`

## 実装内容

`src/main/resources/templates/activity/form.html` のみ変更（DB/Java/Mapper/schema/Excelは変更なし）。

### 1. 区間直接編集後の距離補完

- `handleRouteFieldInput(el)` に、`invalidateAutoDistance(row)` の直後
  `tryAutoRecallDistance(row, {skipSync:true})` の呼び出しを追加した。
- `tryAutoRecallDistance` に第2引数 `opts` を追加し、`opts.skipSync===true` のときは選手の
  出発地点・活動会場への追従（`syncDepartureFromMember`・会場同期ブロック）を一切行わないように
  した。これにより、出発地・到着地のどちらか一方だけを直接編集した場合に、編集していない側の欄が
  選手/会場の値で上書きされることを防いだ（P2指示「直接編集された出発地・到着地を選手の出発地点や
  会場で上書きしない」に対応）。
- 自家用車以外では `tryAutoRecallDistance` 自身のガードにより検索されない。保存済み/手入力済み
  （`costManual==='1'`）の行では同じく検索されない。404・通信失敗・記憶なしの場合は推測値を入れず
  空欄のまま（既存の表示方針を踏襲。追加のトースト等は設けていない）。
- トークン・区間・氏名・行対応・編集状態の再確認は既存の `tryAutoRecallDistance` のガードをそのまま
  利用しており、後退はない。

### 2. 保存済み・手入力済み値の区間変更確認

- 各支出行に `dataset.routeBaseline`（保護された距離/交通費が確立された時点の区間文字列）を導入した。
  記録タイミング:
  - `initRoutes()`: `protectExistingCost`（既存活動の読込・複製除く）時、読込時点の区間を記録。
  - 距離欄の手入力・交通費欄の手入力（`onTransportCostManualInput`）・各スピナー操作: その時点の
    区間を記録。
  - `invalidateAutoDistance()` で値を破棄した時、および `tryAutoRecallDistance` が自動補完に成功した
    時は基準値を削除（純粋な自動補完値は確認対象外のため）。
- `isTransportValueProtected(row)`: `costManual==='1'`（0円明示を含む）を最優先の保護条件とし、
  次いで「自動補完由来でなく(`distAuto!=='1'`)、距離欄に値がある」場合も保護対象とする。
  実装時、最初のバージョンでは `distAuto==='1'` を先にチェックしていたため、自動補完済みの距離に
  対し交通費だけを手動で0円に設定した行を保護対象外と誤判定する不具合があったが、隔離検証中に発見し
  `costManual` を優先するよう修正済み。
- `collectRouteMismatchRows()`: 保護対象の行のうち、現在の実際の区間（`route-hidden`）が
  `routeBaseline` と食い違う行番号を収集する。
- フォーム送信: `<form>` の `onsubmit` 属性を廃止し、`submit` イベントリスナーで
  `e.preventDefault()` → `validateForm()` → 不一致なしなら即 `submitActivityForm()`、不一致ありなら
  SweetAlert2（既存UIの仕組み、キーボード操作可能）で対象行番号を示して確認する方式に変更した。
  「確認して保存」(`isConfirmed`)の場合のみ `submitActivityForm()`（`form.submit()` によるネイティブ
  送信、`submit`イベントを再発火しないため確認フローの無限ループや二重送信を避けられる）を呼ぶ。
  「戻って確認」・Esc・ダイアログ外クリックはすべて送信しない。
  確認ダイアログ表示中は `awaitingRouteMismatchConfirm` フラグで保存ボタン連打・Enter連打による
  二重送信を防止した。
- 離脱警告（`beforeunload`）の後退防止: 既存の `validateForm()` は成功時に無条件で
  `formDirty=false` を設定しており、これをそのまま使うと「区間不一致確認を『戻って確認』でキャンセル
  した」場合でも離脱警告が解除されてしまう回帰が生じることに気づいたため、`formDirty=false` の設定を
  `validateForm()` から削除し、実際にネイティブ送信する直前（`submitActivityForm()`内）にのみ行うよう
  変更した。

## 必須検証（`budget-cycle45-take7-*`、専用隔離環境、port 18099、既存の共用ボリューム・他Take環境は未使用）

- 新規活動: 選手選択→会場変更の順で自家用車・距離記憶ありの行が自動補完されること（宮崎～福岡=300km/5400円）を確認。
- 自家用車以外（バス）では区間を直接編集しても距離欄が無効化されたまま・検索されないことを確認。
- 区間直接編集による自動再取得: 自動補完済みの行（宮崎～福岡）の到着地を直接「鹿児島」へ編集 → 旧値が破棄され新区間（宮崎～鹿児島=120km/2160円）で自動取得されることを確認。
- 記憶なし（404相当）の区間へ直接編集 → 距離・交通費が空欄のまま、合計も即時0へ更新されることを確認。
- 送信値と合計表示: 上記いずれのケースも `calculateTotals()` ベースの表示と、実際に送信される入力値が一致することを確認。
- 保存済み・手入力値・明示0円の区間変更確認:
  - 交通費を明示0円で手入力（costManual確立）→ 区間を直接編集 → `collectRouteMismatchRows()` が対象行を検出し、値（距離・交通費）が変更・上書きされずそのまま維持されることを確認。
  - 保存ボタン押下で確認ダイアログが表示され、「戻って確認」では送信されない（`form.submit()`が一切呼ばれない）こと、再度保存を試み「確認して保存」を選ぶと送信される（`form.submit()`が1回だけ呼ばれる）ことを確認。
  - 実際に保存し、DB上の `transport_route`/`transport_distance_km`/`transport_cost` が表示値（宮崎～鹿児島／300／0）のまま、断定的な修正なしに保存されることを確認。
  - 複数行（2行）同時に不一致を発生させ、確認ダイアログに両方の行番号（1、2行目）が表示されることを確認。
  - 不一致行の区間を基準値まで戻すと、再評価により該当行が不一致一覧から外れることを確認。
  - 既存活動（読込時に `costManual`・`routeBaseline` が記録される）を編集し、区間を直接変更 → Take6で「無警告のまま保存できてしまう」と報告した同一シナリオが、今回は保存前に確認ダイアログで捕捉されることを確認。
- 離脱警告の後退防止: 不一致確認ダイアログを「戻って確認」でキャンセルした直後に `beforeunload` を発火させ、`defaultPrevented===true`（警告が維持されている）ことを確認。
- 複製フロー: 保存済み活動（保護対象値あり）を複製すると、距離・交通費・`costManual`・`routeBaseline` がすべてリセットされ、複製直後は不一致が誤検出されないことを確認。
- NG-4/5回帰（実クリック）: 距離欄のスピナーを実際にクリックし、対象行のみ再計算される（他行の交通費は非干渉）こと、スピナー操作時にも `routeBaseline` が正しく記録されることを確認。
- `mvn -B test` 全171件成功、BUILD SUCCESS。Java/Mapper/schema/Excelへの変更なし。
- `.\mvnw.cmd -q -DskipTests compile` 実行、`target/classes/application.properties` の `app.version` が `v1.12` で一致することを確認。

## 未実施・制約

- 氏名入力中の競合（Take4 NG-6相当）・初期表示時の非発火・6入力順序の全パターン網羅的な再確認は、Take4〜6で既に繰り返し検証済みのロジック（トークン・氏名/行対応照合）に変更を加えていないため、本Takeでは重点項目（新機能の2点）に絞って確認し、網羅的な再実行は行っていない。コード変更箇所（`handleRouteFieldInput`・`tryAutoRecallDistance`のopts追加・`invalidateAutoDistance`のbaseline削除・`initRoutes`等）はいずれも既存ガードを維持したままの追加のみで、Take4〜6で確立した氏名・行対応照合のロジック自体には触れていない。
- 確認ダイアログの文言・表示形式（Swal.fire、行番号の列挙方法）はP2指示の要件を満たす範囲でCCが設計した。Hallmark観点（UI文言の品質）の最終確認はDex(P4)に委ねる。

## バージョン

`app.version` は `v1.12` のまま据え置き（Take2〜6と同様、Cycle45機能が未リリース・配布ZIP保留中の継続修正であり、JS修正のみのため）。

## 次の確認

Dex(P4)でのレビューをお願いします。
