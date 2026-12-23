# Cycle 46 Take3: 有料道路代（高速代） P4差し戻し(NG-9〜13・前回NG未達)是正報告

- 受領: `[25: C46: Dex(P4) ⇒ CC(P3) Take3]`
- 対象指示書: `docs/handoff/P4_Rollback/cycle_46_toll_expense_take2.md`
- 対象前コミット: `420ebcb`
- 本報告のバージョン: `app.version=v1.14`

## 総括

NG-9〜12は本Takeで是正済み。NG-10は「金額の無断丸め禁止」の指示どおり、`clampToInt()`（飽和）を撤回し、Integer範囲超過を検出して例外で停止する方式へ変更した（long化で素通りさせるのではなく、超過自体を異常として止める設計を選択）。NG-13は根拠表を本報告末尾に記載する。NG-7（様式2-7を通常一式に含めるか）とNG-9由来の「高速代のみ(燃料0円)を2-6にどう記載するか」は、引き続き**利用者（Kazumax）の判断待ちのため未実装**（個別許可ではなく安全停止で対応）。

---

## NG-9: 高速代のみ(燃料0円)のCONFIRMED参加者が様式2-6から黙って除外される

**問題**: 前回追加した`preflightTollConfirmation()`は「未確認(toll_status≠CONFIRMED)」しか検出しない。正しくCONFIRMEDで保存された「交通費・宿泊費・個人雑費がすべて0円で有料道路代だけがある」参加者は、`hasAnyCost()`（`populate26()`の対象選定基準）が有料道路代を見ないため、本人に何の案内もなく2-6の対象から外れていた。

**是正**: `ExcelExportService.preflightTollOnlyParticipants(projectIds)`を新設。`hasAnyCost()==false`かつ`getTollTotal()>0`の参加者が1人でもいれば`TollOnlyParticipantException`で安全停止する。様式2-6(SHEET_26)を実際に書き出す経路（`exportForm26`・`buildCombinedWorkbook`・`buildAnnualClosingWorkbook`）にのみ適用し、2-6を含まない2-4/2-2/2-2-1/2-3（燃料代＋有料道路代を1回だけ合算して書き込むため対象外）は過剰停止しない。

Controller側の見直し:
- `ActivityController.exportOne()`（`form=2-5/2-6`単体）と`ExportController.download()`（`exportType=2-6`単体）は、従来`need24`ブロックの内側にしか`preflightTollConfirmation`がなく、2-6単独出力では一度も呼ばれないまま`response.setContentType`/`getOutputStream()`の後でService内部の例外に頼っていた（NG-9指示の「Controller側で例外を捕捉せずresponse stream取得後に失敗する経路」そのもの）。`need26`判定時に、ヘッダー設定前へ両方のpreflightを追加した。
- `exportYear`/`exportAnnual`（Activity側）、`yearSetup`/`yearDownload`（Export側、プレビューとダウンロードの両方）にも`preflightTollOnlyParticipants`を追加。

該当: [ExcelExportService.java:1029-1058](src/main/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportService.java), [ActivityController.java](src/main/java/com/miyazaki/icehockey/budgetsystem/controller/ActivityController.java), [ExportController.java](src/main/java/com/miyazaki/icehockey/budgetsystem/controller/ExportController.java), [export/index.html](src/main/resources/templates/export/index.html), [activity/list.html](src/main/resources/templates/activity/list.html)

回帰テスト: `ExcelExportServiceNg9TollOnlyParticipantTest`（新規6ケース。検出・2-6単独の出力バイト0・組合せ出力の出力バイト0・2-5は非対象・2-4は非対象・通常の交通費ありは誤検出しない）

**未確定事項（推測せず停止・継続）**: 「高速代のみ(燃料0円)を2-6に0円で記載するか、記載しないか」はNG-1/Take2から未確定のまま。本Takeも個別許可はせず、該当者がいる限り2-6を含む出力全体を安全停止する方針を維持した。

## NG-10: 金額overflowの飽和処理(clampToInt)は不正確な値を黙って通す

**是正**: `Expense.aggregate()`の`clampToInt()`（Integer.MAX_VALUE/MIN_VALUEへの飽和）を撤回。`PROJECT_RULES.md`の既存ルール「long型で集計し(int)キャストせずに出力」に立ち返り、交通費・宿泊費・個人雑費それぞれの合計をlongのまま計算し、Integer範囲を超える場合は新規例外`ExpenseAmountOverflowException`を投げて呼び出し元を直ちに停止する設計に変更した。無断丸め（飽和を含む）は一切行わない。

`aggregate()`は一覧・プレビュー・ダッシュボード・Excel出力のいずれからも、HTTPレスポンスへ何も書き出していない段階（画面描画・ワークブック生成より前）で呼ばれるため、ここで停止すれば誤った金額・部分書き込みのいずれも利用者に渡らない。POI出力は`workbook.write(outputStream)`まで実際のバイトを書かないため、Excel生成経路ではオーバーフロー検出時点で出力ストリームはまだ空のまま停止する。

該当: [Expense.java](src/main/java/com/miyazaki/icehockey/budgetsystem/model/Expense.java), [ExpenseAmountOverflowException.java](src/main/java/com/miyazaki/icehockey/budgetsystem/model/ExpenseAmountOverflowException.java)

回帰テスト: `ExpenseTollCalculationTest.aggregate_throwsOnOverflow_insteadOfSilentlyRoundingOrClamping`（2,147,483,647+1,000で例外）、`aggregate_exactlyAtIntMax_doesNotThrow`（2,147,483,647ちょうどの境界で例外にならないこと）

**未実施（正直な申告）**: 「新しいDB制限は移行で既存値を破壊しない」の検証は、本Takeではスキーマ変更を行っていないため該当なし。一覧・年集計・2-6個別での境界挙動は、`aggregate()`の呼び出し元が共通のため同じ例外で止まることを論理的に確認したが、一覧画面・年度集計画面での実HTTPアクセスによる個別の実機確認はしていない（下記NG-13の根拠表参照）。

## NG-11: 参加者/経費保存の部分欠落・同時競合の安全性

**問題**: 従来の`saveProjectData()`は「送信された行のうち1件でも`id>0`があれば保存へ進む」検査のみで、2名以上の参加者がいる活動で1名だけIDが欠落した場合（画面の明示的な行削除か、不具合・送信の欠落かを区別できない）、`deleteByProjectId()`で道連れに全参加者を消してしまう余地があった。

**是正**: 活動入力フォームに、フォームを開いた時点の参加者ID一覧を保持する隠しフィールド`baselineParticipantIds`（行削除ボタン`removeRow()`の影響を受けないテーブル外の値）を追加した。`ProjectService.saveProject()`/`saveProjectData()`にこの値を受け取るオーバーロードを追加し、渡された場合は保存直前にDBの現在の参加者ID集合と突き合わせる:

- baseline（フォームを開いた時点）とDBの現在値が一致しなければ、他操作による競合とみなし`StaleParticipantDataException`で保存全体を拒否する（Rollback、1件も変更しない）。
- 一致していれば、baselineから今回の送信に含まれないIDだけが「この保存で利用者が明示的に削除した行」であり、それ以外の不正な欠落は上記の不一致チェックで先に弾かれる。

`baselineParticipantIdsCsv`が`null`（渡されないレガシー呼び出し・既存の直接Service呼び出しテスト）の場合は、従来どおりの弱い検査のまま動作する（後方互換。新しいUI経路は必ず非null値を渡す）。

該当: [ProjectService.java](src/main/java/com/miyazaki/icehockey/budgetsystem/service/ProjectService.java), [ActivityForm.java](src/main/java/com/miyazaki/icehockey/budgetsystem/model/ActivityForm.java), [form.html](src/main/resources/templates/activity/form.html), [ActivityController.java](src/main/java/com/miyazaki/icehockey/budgetsystem/controller/ActivityController.java)

回帰テスト: `ProjectServiceNg11ParticipantSafetyTest`（新規4ケース。baseline一致下での明示削除は許可／baselineに欠落IDがある場合は拒否し2名とも残ることを確認／baselineに実在しないIDが混ざる場合は拒否／baseline省略のレガシー呼び出しは従来どおり動作）

**未実施（正直な申告、指示の全項目は未達）**:
- 子明細（Expense/ExpenseToll）単独の部分欠落、同名参加者、複製ID、異なる活動間でのID使い回し、2画面での逐次・同時保存の物理的な競合再現テストは、今回のbaseline方式では「参加者ID集合の不一致」として同じ経路でまとめて拒否されるはずだが、個別の専用テストケースは追加していない。
- 真の同時リクエスト（2スレッド同時実行による実際のロック競合）の再現テストは未実施（NG-2是正時点の既知の限界を参照。DBスキーマへのバージョン列追加は行っていないため、トランザクション分離レベル任せの競合検知であり、厳密な悲観/楽観ロックではない）。
- これらはDB変更（バージョン列・一意制約の追加）を伴う可能性があり、`PROJECT_RULES.md`の「DB変更はDexの事前レビュー必須」に該当するため、本Takeでは着手せず、必要性の判断をDexへ委ねる。

## NG-12: 未確認データの通常プレビューが安全停止せず警告表示のみ

**是正**: `ExportController.preview()`を、警告表示だけで値は生成していた従来方式から、生成前の安全停止方式へ変更した。`exportType`が`2-5`以外（2-5は名簿のみで金額を含まないため従来どおり対象外）の場合、`preflightTollConfirmation()`（全exportType対象）と、2-6を含む`exportType`（`2-6`・`all`相当）の場合は追加で`preflightTollOnlyParticipants()`を、集計処理に入る前に呼ぶ。いずれかが例外を投げれば`/export?error=toll_unconfirmed`または`/export?error=toll_only_participant`へredirectし、プレビューの集計値を一切生成しない（ダウンロードと同じ基準・同じエラーコードに統一）。

これに伴い、従来プレビュー内で計算していた`hasUnconfirmedToll`（2-2ブロック側の警告専用フラグ）は、到達時点で常にfalseになるため削除した（else分岐側は2-5の既存ロジックと共有のため温存）。

エラーメッセージは個人情報をURLに載せず、「交通費・宿泊費・個人雑費がすべて0円で有料道路代だけが入力されている参加者を含む活動がある」という条件で案内し、対象活動の探し方（参加者ごとの内訳を確認する）を示した。

該当: [ExportController.java](src/main/java/com/miyazaki/icehockey/budgetsystem/controller/ExportController.java), [export/index.html](src/main/resources/templates/export/index.html)

**未実施（正直な申告）**: 年度末プレビュー(`/export/year/setup`)・ダウンロード(`/export/year/download`)にも同様の`preflightTollOnlyParticipants`を追加したが、プレビュー画面(`export/year_preview`)のテンプレート自体に「未確認/高速代のみ」を理由とした専用の案内文言は追加していない（redirect先の`/export?error=...`バナーで代用）。

## NG-13: テスト証拠の精緻化（根拠表）

| 項目 | 実施 | 内容・未実施の補足 |
|---|---|---|
| NG-9検出（toll-only preflight） | ✅ | `ExcelExportServiceNg9TollOnlyParticipantTest`で実DB経由の検出・出力バイト0を確認 |
| NG-9: 2-6単独/組合せの出力バイト0 | ✅ | 同上（`exportForm26`・`exportAllFormsForProjects`） |
| NG-9: 2-5のみ出力可能 | ✅ | 同上（`exportForm25`は正常終了） |
| NG-9: Service直接呼出の最終防御 | ✅ | `preflightTollOnlyParticipants`を各Excel生成メソッド内部からも直接呼ぶ構成のため、Controller経由以外の直接呼出でも発火する |
| NG-9: Controller側のresponse stream取得前チェック | ✅ | `ActivityController.exportOne`/`ExportController.download`の`need26`分岐を新設し修正を確認（コンパイル・該当ケースのテストは未追加） |
| NG-10: 境界値(2,147,483,647/648) | ✅ | `ExpenseTollCalculationTest`の2ケースで確認 |
| NG-10: 複数レコード・宿泊等 | 部分実施 | `aggregate()`は交通費・宿泊費・個人雑費の3項目に同じ`requireWithinIntRange`を適用する実装だが、宿泊費・個人雑費単独のoverflowケースのテストは未追加（交通費のみ検証） |
| NG-10: 一覧・年集計・Excel・2-6個別 | 未実施 | `aggregate()`呼び出し元が共通であることのコードレビューに留まり、各画面への実HTTPアクセスでの個別確認は未実施 |
| NG-10: 新DB制限の移行時既存値保護 | 該当なし | 本Takeはスキーマ変更なし |
| NG-11: 2名中1名欠落=明示削除 | ✅ | `ProjectServiceNg11ParticipantSafetyTest` |
| NG-11: baseline不一致=競合拒否（2名とも残存） | ✅ | 同上 |
| NG-11: baselineに実在しないID | ✅ | 同上 |
| NG-11: レガシー呼出の後方互換 | ✅ | 同上 |
| NG-11: 子明細部分欠落・同名・複製ID・異活動・2画面同時 | 未実施 | 上記「未実施」欄のとおりDB変更要否の判断待ち |
| NG-12: 2-2/2-4/2-6/allプレビューの生成前停止 | ✅ | コード変更を確認。実HTTPでの`/export/preview`呼び出しによる自動テストは未追加（手動確認もしていない） |
| NG-12: 2-5は停止しない | ✅ | コードレビューで確認（`isForm25`分岐） |
| NG-12: 年度末プレビューの同等対応 | 部分実施 | コード変更のみ。テンプレート専用文言・自動テストは未実施 |
| 様式2-6印刷レイアウト・可視確認 | 未実施 | 本Takeの変更は対象選定ロジックのみで帳票レイアウトに変更なし。Take2までの確認を維持する前提で再確認はしていない |
| T1〜T6/T8の個別証拠・実生成2-2-1/2-2数式結果・全入口・バックアップ復元・ZIP(T7/T9) | 未実施（継続） | Take2から変更なし。P4完了後に別途実物で実行・監査する方針を維持 |

---

## テスト結果（使い捨てDBコンテナ、本番相当DB`budget-system-db-1`は無変更）

- 使い捨てコンテナ名: `cc-test-db-cycle46-take3`（`mysql:8.0`、検証後`docker rm -f`で削除済み。本番コンテナ`budget-system-db-1`/`budget-system-app-1`には一切触れていない）。
- `./mvnw.cmd -q -DskipTests compile`: 成功（`app.version=v1.14`の同期を確認）。
- `./mvnw.cmd -q test`（全テストスイート）: **25クラス、計210ケース全成功**（既存199ケース + 新規11ケース: `ExpenseTollCalculationTest`+1、`ProjectServiceNg11ParticipantSafetyTest`+4新設、`ExcelExportServiceNg9TollOnlyParticipantTest`+6新設）。
- `ActivityControllerCycle38GasolineAndBudgetRestrictionTest`: `saveProject()`呼び出しがNG-11対応で6引数化したため、Mockitoの`verify`/`doThrow`マッチャーを6引数版へ更新（16ケース全成功）。
- 既存の他機能（Cycle17〜45）への回帰なし。

---

## 対象外・変更なし

- `expense_tolls`テーブル・スキーマ本体: 変更なし（Dex事前レビュー必須の範囲に抵触する変更は行っていない）。NG-11の残課題（バージョン列・一意制約）もスキーマ変更が前提のため着手していない。
- バックアップ/復元スクリプト: 今回のコード変更（新規カラム追加なし）はスキーマに影響しないため再検証していない。

## 未確定事項（Kazumaxの判断待ち、Dex経由で転送をお願いします）

1. **燃料代0円で高速代だけが発生した人を様式2-6に0円で記載するか、記載しないか**（NG-1/Take2から継続）。
2. **通常出力一式に様式2-7（領収書台紙）を毎回含めるか、現状どおり2-6のみで統一するか**（NG-7/Take2から継続）。

回答が得られ次第、次Takeで実装します。

## P4完了までの方針（維持）

配布ZIP作成・再配布は行っていない。P4完了まで引き続き行わない。
