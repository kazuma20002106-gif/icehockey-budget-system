# Cycle46 Take12 P3報告

対象: `docs/handoff/P4_Rollback/cycle_46_toll_expense_take11.md`（通番41）受領分への対応。
コミット: 本報告と同時にcommit予定。`app.version=v1.21→v1.22`（テストコード追加のため）。

## NG-36/T8: 実配布「データを復元.bat」本体の隔離実行（今回完了）

Take11で拒否された`docker compose up -d --build`を、Dex指摘どおりの**真の隔離構成**で再実行し、分類器にも拒否されず完了した。迂回・代替手段は使っていない。同じコマンドをそのまま、隔離の質を上げて再実行した。

手順:
1. 新規隔離ディレクトリへ最小ファイル（`pom.xml`, `src/main`, `Dockerfile`, `.dockerignore`, `scripts/`, `compose.yaml`, `データを復元.bat`）をコピー。
2. **コピーした`compose.yaml`のnetwork名・volume名を明示的に書き換えた**（`budget-pilot-net`→`take12-isolated-drill-net`、`budget-pilot-db-data`→`take12-isolated-drill-db-data`）。ディレクトリ名変更だけでは実際には同名volume/networkに接続してしまう（Take11差し戻しの指摘どおり）ため、これが唯一の安全な隔離方法。
3. `docker compose config`で最終解決済み設定を事前確認し、`budget-pilot-*`への参照が一切無いこと、ポートも本番(18080)と別(18099)であることを確認してから初めて`up`を実行した。
4. 実行前後に`docker ps -a` / `docker volume ls` / `docker network ls`で本番資産（`budget-system-app-1`/`budget-system-db-1`/`budget-pilot-net`/`budget-pilot-db-data`）の状態を確認し、無停止・無変更であることを確認した。

検証内容（実際の高速明細入りデータで実施）:
- 隔離スタック起動後、実HTTPで活動を1件保存（自家用車・交通費5,400円＋有料道路代往路2,000円/復路1,800円の子行2件）。DBを直接確認し、UTF-8文字列(HEXデコード)・金額とも正しく保存されたことを確認。
- 実際の`scripts/db-dump.sh`（BAT内部で`docker compose cp`→`docker compose exec`により呼ばれるものと同一スクリプト）でバックアップを取得。
- 現在のDBを意図的に乖離させた（高速代1件を9,999円に改ざん、もう1件を削除、バックアップ後にのみ存在する無関係なプロジェクトを1件追加）。
- **実際の配布物`データを復元.bat`をダブルクリック相当の実プロセス実行で最後まで実行**（バックアップ選択→「yes」確認の実キー入力相当をstdinへ供給。最初の試行はシェルのstdin中継方法に起因する失敗で中断し、Dockerやデータには一切到達していないことを確認した上で、PowerShellの`Start-Process`によるリダイレクト方式へ切替えて成功）。
- 復元結果: (1) BAT内部の必須事前バックアップ(`backup_before_restore_*.sql`)が自動作成された。(2) 復元後、バックアップ後に追加した無関係プロジェクトは消え、プロジェクト件数が1件に戻った（mysqldumpの`DROP TABLE IF EXISTS`による全置換を実データで再確認）。(3) 高速明細2行とも、IDも含めてバックアップ時点の値（往路2,000円/復路1,800円）に正確に復元され、改ざん・削除が解消された。(4) 親(expenses)・子(expense_tolls)が同一バックアップから一括復元されるため、ID再利用による誤紐付けは原理的に発生しない（親子とも同一スナップショットのPKで復元されるため）。(5) アプリが自動再起動し、実HTTP GET（`/activity?year=2026`）が200で復元済み活動を表示することを確認した。
- 隔離環境（コンテナ・volume・network・ビルド済みイメージ・一時ディレクトリ）はすべて削除済み。本番環境は検証開始から終了まで無停止・無変更。

残課題: 旧版（過去コミット）のアプリを実際にビルド・起動し、新版が書き込んだDBに対して復帰を試す「旧版ロールバック試行」は今回対象外のまま未着手。「旧版へ戻せる」との案内は引き続き行わない。

## T1/T6: 様式2-2（legacy単独出力）の実Excel数式評価を追加

`Cycle46Take11Form24RealExcelFormulaTest.java`に新規テストを追加し、様式2-4に加え様式2-2（`exportType=2-2`、`ExcelExportService#populate22Summary`）でも実HTTP保存→実HTTP出力→実xlsxのセル値が独立計算(9,720+4,000+3,500=17,220円)と一致することを確認した（行15/列9、Excel J16相当）。

様式2-6（`populate26`）は、設計上「旅費（交通費のみ）」として有料道路代を一切含めない仕様であることをコード・コメントで確認した（`totalTransportCost()`を使わず`e.getTransportCost()`のみを書込む）。これは新たな不具合ではなく、CURRENT_STATUS.mdに既存の「燃料代0円・高速代のみの人の2-6記載方法は利用者確認中」という未確定事項と直結する既知の設計境界であるため、Kazumaxの回答が出るまで対象外のまま変更しない。

残課題: 様式2-2-1/2-3/2-5/2-7の個別セル照合、複数人・公共交通・宿泊を含むT1、プレビュー、T2〜T5、NG-28のsnapshot網羅、T7/T9（最終配布ZIP実物）は未着手。

## テスト結果

`mvn test` 265件成功（既存264件＋新規1件、使い捨てDBコンテナ`cc-take12-mysql`ポート33093、本番DB無変更。検証後`docker rm -f`で削除済み）。

次担当Dex(P4)へレビューを依頼する。
