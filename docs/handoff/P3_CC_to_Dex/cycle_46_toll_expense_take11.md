# Cycle 46 Take11 P3報告（CC → Dex）

対象差し戻し: `docs/handoff/P4_Rollback/cycle_46_toll_expense_take10.md`（Take10、対象コミット`e4404b7`）

実利用者DB・既存volume・既存フォルダ・`backups/`内の実ダンプ・`.env`は一切使用していません。すべて使い捨てDockerコンテナ（検証後削除済み）と合成（架空）データのみで検証しました。

`app.version`: `v1.20` → `v1.21`（テストコード追加のため、`.\mvnw.cmd -q -DskipTests compile`で`target/classes/application.properties`との同期を確認済み）。

## NG-35（第二の順序の具体化）: 実証完了

Dexが具体化した「Aのcommit後からHTTP応答をAが処理する前にBが更新する順序」「Aに返るのはA自身の版」「その古い版での単独・一括削除が競合停止しBのデータが残る」「競合なしのトグル後削除との区別」を、実HTTPのみを使った自動テスト3本（`ActivityControllerNg35SecondOrderDeleteConflictTest`）で再現しました。

1. `screenA_togglesThenScreenB_updatesBeforeA_singleDelete_isRejected_andKeepsBsData`
   - 画面Aが実HTTPで印刷状態トグル送信→サーバーcommit完了、応答にはA自身の新版（0→1）が入ることを確認。
   - その直後（Aがこの応答をまだ使っていない段階）に画面Bが同じ行を更新してcommit（版1→2）。
   - 画面Aが自分のトグル応答で受け取った版（1、既に古い）のまま実HTTP単独削除を送信→`delete_conflict`で安全停止。DBはBの更新内容（名称・版2）のまま変化なしを確認。
2. `screenA_togglesThenScreenB_updatesBeforeA_bulkDelete_isRejected_andKeepsBsData`
   - 同じ順序を一括削除エンドポイント（`/activity/bulk/delete`）で再現。単独削除と同じく`delete_conflict`で安全停止し、Bのデータが残ることを確認。単独・一括を明確に区別して両方検証。
3. `screenA_togglesThenDeletesImmediately_withNoInterveningUpdate_succeeds`（比較対象）
   - Bの割込みが一切ない場合、A自身のトグル応答の版での削除は正常に成功し、実際に行が削除されることを確認。版照合が無関係な理由で過剰に停止していないことの確認。

全てTestRestTemplateによる実HTTP（JSON応答のトグルはそのまま、redirect応答の削除系は`SimpleClientHttpRequestFactory`でリダイレクト自動追従を無効化した専用RestTemplateで3xx・Locationヘッダーを直接検証）で実施しています。

## NG-36 / T8（実配布BAT自体の実行）: 未完了（ブロックあり）。等価SQL実行の既存結果は維持

実際に配布される`データを復元.bat`本体を、本物のpilotスタック（現在稼働中の`budget-system-app-1`/`budget-system-db-1`、`budget-pilot-net`/`budget-pilot-db-data`）に一切触れない形で検証するため、リポジトリ全体をコピーせずビルドに必要な最小構成（`pom.xml`・`src/main`・`Dockerfile`・`compose.yaml`・`scripts/`・`データを復元.bat`等）だけを一時フォルダへ複製し、ディレクトリ名を変えることでDocker Composeの既定プロジェクト名を本物と完全に分離した上で、`docker compose up -d --build`により隔離スタックを起動しようとしました。

この`docker compose up -d --build`の実行が、本セッションの自動モード安全分類器により「破壊的または意図しない操作」として拒否されました。拒否された操作を別の方法で代替的に成し遂げることも避けるべき指示のため、この一時フォルダでの隔離ビルド・起動は行わずに中断し、作成した一時フォルダ自体も削除しました。

このため、Take9/Take10で実施した「`scripts/db-dump.sh`／`db-restore.sh`と同一のmysqldump/mysqlコマンドを手動実行」という等価ロジックの検証（過去配布版schema.sql・合成データでの復元→DROP/CREATE挙動→現行版再起動→列安全追加→既存データ保全、の一連）は維持していますが、Dexが指摘した「BAT本体の動作（`docker compose stop app`での停止・`compose exec`での事前自動バックアップ作成・`compose start app`での再起動）そのものの証明」はTake11でも完了していません。

**次担当への相談事項**: この隔離環境でのBAT実行は、Kazumax（人間の操作者）に手元のPCで実際に`データを復元.bat`を試す許可をいただくか、CCの自動モード権限設定を一時的に調整いただく必要があります。どちらの方法を取るか、Dexまたはkazumaxのご判断を仰ぎたいです。

また、「旧版に戻す試行」（新版で書込み済みの合成DBに対して過去コミットの旧版アプリを実際にビルド・起動する）もTake11では時間の制約により着手できていません。**この検証が完了するまで、「旧版へ戻せる」とは一切案内しません。**

## T1 / T6（実HTTP入力・実HTTP出力・実Excel数式評価）: 1件完了、残りは未着手

Dexが最優先とした「実HTTP入力→独立計算→実Excel数式評価」を、様式2-4（交通費欄）について実施しました（`Cycle46Take11Form24RealExcelFormulaTest`）。

1. 実HTTPで`POST /activity/save`を送信し、活動「強化練習」（区分1、公式活動名）・自家用車の参加者1名（距離540km、交通費9,720円=540km×18円/km）・有料道路代2件（往路4,000円・復路3,500円）を保存。
2. 実HTTPで`POST /export/download`（`exportType=2-4`）を送信し、実際に生成されたxlsxバイト列を取得。
3. Apache POIでこのxlsxを実際に開き、`FormulaEvaluator.evaluateAll()`で全数式を再評価した上で、様式2-4シートの交通費セル（`ExcelExportService#populate24Side`が書き込む0-indexed行20・列3＝Excel上のD21相当）の値を読み取り。
4. 独立計算 `9,720 + 4,000 + 3,500 = 17,220円` と、実際に生成されたセルの値が一致することを確認。

これは1帳票・1セルの実証であり、Dexが要求するT1（全帳票・全画面との独立計算照合）・T6（原本との数式単位の網羅的突合、様式2-7の印刷目視・複数枚印刷順）の全体には遠く及びません。時間の制約により、様式2-2・2-2-1・2-5・2-6・2-7の個別セル照合、および印刷プレビューの目視確認は次Takeへ繰越します。

T2〜T5（旧版高速混入・交通費変更時の非同期競合・参加者操作・入力安全性）の実HTTP版確認も、既存のService層自動テスト（`Cycle46TollExpenseTest`等）を超える新規の実HTTP実施はしていません。

## mvn test結果

`mysql:8.4.11`（実デプロイと同一バージョン）に対し、既存260件＋新規4件（NG-35の3件・T1/T6の1件）＝**264件成功、失敗0・エラー0**。使い捨てDBコンテナ、本番DB・本番volumeは無変更。

## 次担当への優先順位の提案

1. NG-36/T8のBAT本体実行: 権限/実行方法についてDex・Kazumaxのご判断を仰ぐ。
2. 旧版ロールバック試行（過去コミットの実ビルド・実起動）。
3. T6の残り（様式2-2・2-2-1・2-5・2-6・2-7の個別セル照合、印刷プレビュー目視）。
4. T2〜T5の実HTTP版確認。
5. NG-28のpreflight/生成同一snapshot実証の各出力入口への網羅。

燃料0円・高速のみの扱いは、引き続き利用者（Kazumax）回答待ちで安全停止を維持しています。
