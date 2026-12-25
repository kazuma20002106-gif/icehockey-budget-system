# Cycle46 Take13 P3報告

対象: Take12差し戻し(`docs/handoff/P4_Rollback/cycle_46_toll_expense_take12.md`)のT8重要ケース・T1/T6拡張。
`app.version=v1.22→v1.23`（テストコード追加のみ）。

## 1. T8最重要ケース: 旧版dump(tollテーブルなし)を実配布BATで新版DB(toll保有)へ復元 — **危険を実証**

Dex指摘どおり、前Take(Take12)の「新版dump→新版DB」の復元成功だけでは、以下は未証明だった:
- 復元先に新版の親・高速明細(`expense_tolls`)が存在する状態で、`expense_tolls`を含まない**旧版**dumpを実配布の復元BATで読み込んだ場合の挙動
- 旧dumpのDROP/CREATE、残存子表、親ID重複・誤紐付け、再起動時の実データ・金額・確認状態

### 手順(すべて実際のDocker・実HTTP・実配布ファイルで実施、本番と無関係な隔離環境)

1. 実在する旧commit(`3872158`、Cycle38時点＝`expense_tolls`導入(`b146f89`)の直前)から`git archive`でソース一式を取得し、専用隔離ディレクトリへ展開。
2. コピーした`compose.yaml`の`networks:`/`volumes:`の`name:`を`take13-isolated-rollback-net`/`-db-data`へ書き換え、専用`.env`(ポート18097・専用DB名/資格情報)を設定。`docker compose config`で本番`budget-pilot-*`・ポート18080への参照ゼロを事前確認してから`docker compose up -d --build`を実行(分類器の拒否なし)。
3. 旧版アプリへ実HTTPでtollを含まない活動1件を保存(`expenses.id=1`、`project_participant_id=1`)。
4. 実際の`scripts/db-dump.sh`(本物の配布スクリプト)でこの時点の正真の「旧版バックアップ」を取得(`expense_tolls`table・`toll_status`列は一切含まれない。`expenses`のAUTO_INCREMENT=2であることをdump内のCREATE TABLE文で確認)。
5. 同じ隔離ディレクトリ・同じDB volumeの上で、アプリのソースだけを現行版(本Take13時点のHEAD、`expense_tolls`対応版)へ差し替えて再ビルド・再起動(実際のアップグレード経路を再現)。再起動時に`schema.sql`が自動実行され、`expenses.toll_status='LEGACY_UNCONFIRMED'`の付与・`expense_tolls`テーブルの新規作成を実DBで確認。
6. 新版へ実HTTPで、高速代付きの活動1件を追加保存(`expenses.id=2`・`toll_status='CONFIRMED'`、`expense_tolls`に`expense_id=2, amount=9999`の子行1件)。
7. 実際の配布物「データを復元.bat」本体を、PowerShellの`Start-Process`(`-RedirectStandardInput`に`1\r\nyes\r\n`、`-RedirectStandardOutput`、`WaitForExit`タイムアウト制御)で最後まで実行し、手順4の**旧版dump**を選択して復元。
   - 事前安全バックアップ(`backup_before_restore_*.sql`)が自動作成されたことを確認。
   - 「Restore complete.」「The app has been restarted.」まで到達。

### 復元直後に実DBで確認した結果(危険の実証)

- `projects`: 旧版の活動(id=1)のみが復元され、新版で追加した活動(id=2)は消滅(ここまでは設計どおり正しい)。
- `expenses`: 復元直後(アプリ再起動前)は`toll_status`列自体が消滅(旧dumpのCREATE TABLE定義がそのまま適用されたため)。アプリ再起動後、`schema.sql`が再度`ADD COLUMN`し、復元された旧活動の経費(id=1)に`toll_status='LEGACY_UNCONFIRMED'`が付与された。AUTO_INCREMENT=2(旧dump時点のまま)。
- **`expense_tolls`テーブルは一切DROP/CREATEされず、復元前のまま残存**(`id=1, expense_id=2, amount=9999`)。旧dumpに`expense_tolls`への言及が全くないため、復元処理はこのテーブルに触れない。この時点で`expense_id=2`はどの`expenses`行も指さない孤立行。
- **実HTTPで全く無関係な新規活動(高速代の入力を一切していない)を1件保存したところ、その経費が新規採番で`id=2`になり(AUTO_INCREMENTが旧dump時点の値から継続するため)、`LEFT JOIN expense_tolls ON t.expense_id = e.id`の結果、孤立していた9999円の高速代行がこの新規・無関係な活動へ無断で再結合された。**この新規経費の`toll_status`は通常どおり`CONFIRMED`であり、既存の「未確認高速代は出力前に安全停止する」(`preflightTollConfirmation`、LEGACY_UNCONFIRMEDのみ検査)はこの誤結合を一切検知しない。実データでの再現性・原因(AUTO_INCREMENT継続による経費ID再利用と、`expense_tolls`が復元の対象外であることの組合せ)を確認済み。

### 復旧・fail-safeの確認(同一シナリオ内)

- 上記の危険な復元の直前にBATが自動作成した安全バックアップ(`backup_before_restore_*.sql`)を同じBATで復元したところ、問題発覚前の状態(活動1件目=旧版・活動2件目=新版・高速代が正しい経費へ紐付いた状態)へ正確に復帰することを確認。データ消失・さらなる誤結合はなし。
- 同一シナリオ内で`scripts/db-dump.sh`を一時的に失敗するよう改変し、復元を試みたところ、「[ERROR] The safety backup failed. Restore was NOT performed.」で停止し、アプリは起動されないまま、DBは一切変更されないことを確認(空の事前バックアップファイルも残らない)。

### 対応方針

Take12差し戻しの指示どおり、**危険が実証されたため実装は一切変更していない**。隔離環境(コンテナ・volume・network・イメージ・ディレクトリ)は検証後に完全削除し、本番環境(`budget-system-app-1`/`-db-1`/`budget-pilot-net`/`budget-pilot-db-data`)は検証全体を通じ無停止・無変更(`docker ps`/`volume ls`/`network ls`で確認済み)。原因・再現条件は上記のとおり特定できているため、是正方針(例: 復元後に`expense_tolls`の孤立行を検出して安全停止する、復元時に対象外テーブルの扱いを明示検査する等)はAir(P1)設計→Dex(P2)事前監査を経てから着手する。

## 2. T1/T6: 年度末総括様式２－２のシート間参照数式(Q17/X17/AE17→J17)を実証

Take12までの検証はlegacy単独`exportForm22Summary`(`SHEET_22`＝様式２－２－１の直接書込みセル)止まりで、年度末総括「様式２－２」(`SHEET_22_OVERVIEW`)のシート間参照数式は未検証だった。テンプレート実測(`書類.xlsx`)で該当式を確認:

```
J17 = SUM(Q17:AK18)
Q17 = '様式２－２－１　事業別決算書（選手強化費）'!J16   (ExcelExportService#writeTraining221: row15,col9)
X17 = '様式２－２－１　事業別決算書（トップチーム活用)'!J16
AE17 = '様式２－２－１　事業別決算書（ふるさと）'!J16
```

新規テスト`Cycle46Take13AnnualClosingFormulaTest`で、実HTTP(`/users/new`)で操作ユーザーを作成・有効化→実HTTPで区分1「強化練習」・交通費9720円・高速代2件(4000円/3500円)の活動を保存→実HTTP(`GET /activity/export/annual`、年度末決算書類一式の実エンドポイント)でダウンロード→Apache POIでワークブック全体の`FormulaEvaluator.evaluateAll()`実行後、様式２－２シートのJ17が独立計算(9720+4000+3500=17220円)と一致し、Q17(参照元の2-2-1!J16)も同じ値であることを確認した。

なお区分2(トップチーム)は`preflightOfficialProjectNames`により年度末出力自体が常に安全停止する既存設計(専用様式2-4未実装)のため、本検証の対象外(既存の仕様どおり)。

## 3. 燃料ありケースの様式2-6（高速代を含めないことの実証）

既存コード(`form26TransportCost`)は燃料代のみを使う設計であることをコードで確認済みだが、実Excel値での確認はまだ値1件(legacy単独)に限定。今回は時間の制約でT1/T6の優先実証(年度末J17)を先に完了し、通常ケース(燃料>0+高速>0)の様式2-6実Excel検証は次Takeへ繰越す。燃料0円・高速のみの例外は引き続きKazumax回答待ちで安全停止を維持。

## 4. 未着手・繰越事項

- T2〜T5(複数参加者・公共交通・宿泊を含むケースの実HTTP/実Excel)
- 様式2-2-1(選手強化費以外)・年度総括2-2の他費目セル・様式2-3・2-5・2-7の個別セル照合、印刷プレビュー目視
- NG-28各出力入口のpreflight/生成snapshot実証の網羅
- T7/T9(最終配布ZIP実物での実行)
- 旧版アプリへの実際のロールバック運用(「旧版へ戻せる」との利用者向け案内は未着手のまま。今回のT8検証は復元**機能の挙動検証**であり、旧版アプリでの継続運用性を保証するものではない)
- 本報告のT8で発見した危険(孤立`expense_tolls`行の再結合)への是正実装は、Air(P1)設計→Dex(P2)事前監査を経てから着手する(未着手)

## 5. テスト結果

`mvn test`: 使い捨てMySQL8.4.11コンテナ(本番DB無変更)で**266件成功**(既存265件＋新規1件、失敗0・エラー0)。コンテナは検証後削除済み。

## 6. 次担当

Dex(P4)。特にT8の危険実証(孤立`expense_tolls`行の再結合)の再現条件・証拠を確認し、是正要否・優先度・担当順序(Air設計からの完全プロセス要否)を判定願います。
