# Cycle 46: 有料道路代（高速代）の入力・集計と帳票反映 — P3報告

## 受領指示

`docs/handoff/P2_Dex_to_CC/cycle_46_toll_expense.md`（Dex(P2)条件付き監査）。判断A〜EはKazumaxが「全部おすすめでOK」（Air(P1) Blueprintの暫定案＝推奨案を全採用）と回答し、実装のフルプロセスが解禁された。

## 1. 確定した仕様（判断A〜E、いずれもAir推奨案採用）

- **A**: 往路・復路の2枠をUI上で初期表示し、乗り継ぎ等で3区間以上ある人だけ「＋区間を追加」ボタンで増やす。上限は1人10区間（超過は保存時にバリデーションエラーで拒否、黙って切り捨てない）。
- **B**: 様式2-4強化の内訳欄に、活動内の有料道路代合計が1円以上の場合のみ「領収書添付」の文字を自動印字する（架空のページ番号は出力しない＝空欄のまま、利用者が出力後に手書き/追記）。
- **C**: 旧データ（`toll_status='LEGACY_UNCONFIRMED'`）を含む対象行がある場合、該当帳票の生成前に安全停止し、編集画面で個別に確認・保存させる。各参加者・各経費を個別に確認できる設計（活動単位の一括確定はしない）。
- **D**: 2-7は原本の台紙を維持し変更なし（本Cycleのスコープ外、既存仕様を踏襲）。
- **E**: 自家用車のみ有料道路代を入力可能。バス・電車等の公共交通の実費は変更しない。入力済み明細がある状態で交通手段を自家用車以外へ変更しようとした場合はUI側で警告し保存を止める（消去しない）。

## 2. 技術変更内容

### データ層
- 新規子テーブル `expense_tolls`（`expense_id` FK, `sort_order`, `direction_label`, `route_label`, `amount`、`ON DELETE CASCADE`）。
- `expenses` に `toll_status`（`LEGACY_UNCONFIRMED` / `CONFIRMED`）, `toll_confirmed_at` を追加。マイグレーション直後の既存行は全て `LEGACY_UNCONFIRMED`。新規保存・利用者の明示確認（チェック）を経た行は `CONFIRMED`。
- `Expense.java`: `getTollTotal()`（null安全な合算）, `isLegacyUnconfirmedToll()`（自家用車・交通費>0・LEGACY_UNCONFIRMEDの3条件を満たす行だけ対象）, `aggregate()`の long集計化とtoll_status伝播（1件でもLEGACY_UNCONFIRMEDが混ざれば集約後もLEGACY_UNCONFIRMED）。

### 保存時のサーバー側検証（`ProjectService`）
- Dex指摘1（参加者の全削除→再作成による明細消失リスク）への対応: 削除前にDBの現在値（`member_id`キー）で旧Expenseを対応付け、クライアント送信値ではなくDBの実際の状態で`isLegacyUnconfirmedToll()`を判定する。
- Dex指摘3・4（NULL/0円を安全側に扱う、クライアントの確認フラグを信用しない）への対応: `resolveTollStatusAndValidateTolls()`が、DBから読んだ旧状態が未確認のときだけ、利用者の明示チェック（`tollConfirmed`）の有無で遷移を決める。未チェックのまま新規toll追加は`TollValidationException`で保存全体を拒否・ロールバック（二重計上防止）。チェックなし・toll追加なしの他項目編集はLEGACY_UNCONFIRMEDのまま維持（誤確定防止）。
- 区間空欄・金額0/未入力の行は「未使用」として除外。金額>0で区間空欄、金額が0〜999,999円の範囲外、区間200文字超、10区間超は保存時にバリデーションエラーで拒否。

### 帳票（Dex指摘6・8、契約表の実装）
- `form26TransportCost(e)`（燃料代のみ、様式2-6専用）と `totalTransportCost(e)`（燃料代＋有料道路代、様式2-4/2-2-1/2-2/2-3専用）をExcelExportServiceへ追加し、2-6とそれ以外で使う金額APIを分離。
- `UnconfirmedTollDataException` + `preflightTollConfirmation(List<Integer> projectIds)`を実装し、様式2-4・2-2(legacy)・2-2-1/2-2/2-3年度末・組合せ出力の計4主要生成経路に安全停止を組み込み。2-5（名簿）・2-6（燃料代のみ）は契約どおり対象外。

### 画面集計（実装中に自力発見・追加修正した漏れ）
- Excel出力だけでなく、`ActivityController.list()`の「決算書計上額」列・grandTotal、`DashboardController`の同種集計、`ExportController`の出力ページプレビュー（まとめ合計・個別プレビュー）にも`getTollTotal()`の加算が必要なことに気づき、実機検証（活動一覧の決算書計上額が修正前後で正しく変化すること）まで確認して追加修正した。

### UI（`form.html`、Dex指摘2対応）
- 兄弟`<tr>`を追加せず、既存の`expense-row`内に新しい`<td class="toll-cell">`を収める設計とし、`querySelectorAll('tr')[idx]`方式の既存DOM索引ロジックを一切変更していない。行削除・並べ替え時の再索引（`setRowNames()`）もネスト名（`.tolls[0].amount`等）を含めて正しく動作することを確認済み。

## 3. 移行前後の状態・未確認分の停止基準

- 移行直後: 既存の全Expenseは`toll_status=LEGACY_UNCONFIRMED`。金額・既存の交通費は一切変更しない（距離×18円等での自動再計算は行わない）。
- 停止基準: 対象行（自家用車・交通費>0・LEGACY_UNCONFIRMED）が1件でも含まれる場合、2-4/2-2(legacy)/2-2-1・2-2・2-3年度末/組合せ出力の生成を302リダイレクト＋日本語エラーメッセージで停止する。2-5単独・2-6は従来どおり出力可能（契約どおり）。
- 解除条件: 当該行を編集画面で開き、「有料道路代が含まれていないか確認した」チェックを入れて保存した時点でCONFIRMEDへ遷移する（toll追加の有無を問わない）。

## 4. 実施した検証

### 4.1 実機検証（ブラウザ、Docker pilot環境）
- 新規追加→保存→CONFIRMED確認、旧データへチェックなしでtoll追加→保存拒否・ロールバック確認、チェック付き保存→CONFIRMED遷移確認、画面集計（活動一覧・ダッシュボード・出力プレビュー）への反映確認、Excel出力の安全停止→確認後の出力成功を確認。
- 実際にダウンロードした様式2-4・2-6のxlsxをPythonでセル値解析し、2-4が燃料代+高速代の合算・「領収書添付」印字・計が正しいこと、2-6が燃料代のみであることを実ファイルで確認済み。

### 4.2 自動テスト（本セッションで新規追加）
- `ExpenseTollCalculationTest.java`（DB不要の純粋ロジック）: `getTollTotal()`の合算・null安全性、`isLegacyUnconfirmedToll()`の各条件分岐、`aggregate()`の合算・status伝播・null/空リスト処理。
- `Cycle46TollExpenseTest.java`（`@SpringBootTest`、使い捨てDBコンテナで実行）: 新規参加者への高速代保存、旧データへの未確認追加拒否・ロールバック（独立した物理トランザクションで検証、`Cycle21SafetyAndTransactionTest`と同じ前提）、チェックのみでの確定遷移、チェック+追加の組合せ、他項目編集のみでの未確認維持、非自家用車でのtoll拒否、金額>0/区間空欄の拒否、金額範囲外の拒否、未使用行の除外、全削除再作成パターンでのtoll再構築、の計10ケース。
- 実行結果: 本番相当データが入った`budget-system-db-1`には一切触れず、同一ネットワーク上の使い捨てMySQLコンテナ（検証後に削除済み）に対して実行し、新規2テストファイル（20ケース）および既存の全テストスイートがすべて成功（`mvn test`、exit code 0）。

### 4.3 バックアップ/復元スクリプトとの整合性検証（Dex指摘5・T8対応）
- 本番・開発用コンテナとは完全に別の専用ネットワーク・使い捨てDBコンテナ2台（ソース/復元先）を用意し、`src/main/resources/schema.sql`で初期化後、Cycle46のtoll付きデータ（`expense_tolls`2行、`toll_status=CONFIRMED`、`toll_confirmed_at`付き）を投入。
- `scripts/db-dump.sh`/`scripts/db-restore.sh`と全く同じコマンド（`mysqldump --single-transaction --quick --routines --events --triggers --no-tablespaces`／`mysql --binary-mode=1`）で、空の復元先DBへダンプ→復元を実施。
- 結果: `expense_tolls`の外部キー制約（`ON DELETE CASCADE`）を含むスキーマ、行データ（金額・区間・toll_status・toll_confirmed_at）が文字化けなく完全に一致することを確認。既存の復元手順（スキーマ全体をダンプ/復元）は、Cycle46の新テーブル・新カラムに対して特別な追加対応を要しない。
- 検証完了後、専用ネットワーク・コンテナは完全に削除し、実環境には一切触れていない。

## 5. 対象外・未実施

- **配布ZIP作成・再配布（P2契約T9）**: 契約書に「新版ZIPはP4後に別途クリーン作成・監査」と明記されている。また`CURRENT_STATUS.md`の時点でCycle45のv1.12配布ZIPがまだKazumaxの受入待ちであり、Cycle46を含めた新しい配布ZIPの作成は、Dexの事前監査（更新BATのEXPECTED_VERSION、禁止物監査、実機ダブルクリック検証等、Cycle44/45と同水準の重い隔離検証）を要する別工程と判断し、本Cycleでは実施していない。P4完了後、Dexの指示に従って別途着手する。
- **T7（過去配布版での更新BAT実機検証）**: 上記と同じ理由でZIP作成時に実施予定。本Cycleはスキーマ・ロジックの変更のみで、更新BAT自体（`データを引き継いで更新.bat`）には触れていない。
- **様式2-4ふるさとの「領収書添付」印字**: Dex契約表（Section3）に強化2-4の印字は明記されているが、ふるさと2-4については明記がないため、トップチーム安全停止等の既存制約を壊さないよう**未実装**とした。要確認事項として以下に記載。
- **2-6からの高速代のみ対象者の除外（Dex指摘8「判断H」相当）**: 根拠不十分なため独自に確定仕様化せず、現状維持（2-6は燃料代のみを表示、高速代のみの人物を特別扱いで除外する処理は追加していない）。

## 6. Dexへの質問

1. 様式2-4ふるさとについても、強化2-4と同様に「有料道路代1円以上で『領収書添付』を印字」する仕様を適用すべきか。適用する場合、トップチーム安全停止・新規区分制限との兼ね合いをどう扱うか指示を頂きたい。
2. 2-6で「高速代のみ発生し燃料代が0円」の参加者の扱い（表示するか、0円のまま含めるか）について、Dex指摘8の「判断H」に相当する結論がまだ出ていない。現状は特別な除外処理を入れていないが、このままでよいか確認したい。

## 7. コミット

本報告書作成時点でまだコミットしていない。Cycle46関連ファイル（新規子テーブル・サービス層・テスト・UI等）のみを対象に、次のコミットでまとめて登録する予定。

## 結論

Dex(P2)契約のSection1必須修正1〜4・6・8、Section2データ契約、Section3帳票別セル契約（2-6/2-4）、Section4受入表のT1〜T6に相当する範囲を実装・検証済み。T7・T9（配布ZIP関連）はP4完了後の別工程として対象外とし、T8（バックアップ整合性）は本報告の検証で実施済み。Dex(P4)のレビューを依頼する。
