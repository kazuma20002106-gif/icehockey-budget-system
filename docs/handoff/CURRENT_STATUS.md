# CURRENT STATUS

Handoff通番（最新）: 69
Open handoffs:
- 64／CC(P3)／通番61完了後に復元方式の限定PoC・設計／`docs/handoff/P2_Dex_to_CC/cycle_46_restore_integrity_revised.md`
- 69／Dex(P4)／Take3レビュー待ち／`docs/handoff/P3_CC_to_Dex/cycle_46_furusato_form23_take3.md`

## Cycle46 NG-39是正Take3: NG-43〜45是正完了（Dex(P4)レビュー待ち）

- P3報告: `docs/handoff/P3_CC_to_Dex/cycle_46_furusato_form23_take3.md`。`app.version=v1.29→v1.30`。
- NG-43: `findCategoryRow`の部分一致フォールバックを、検索対象(category)自体が既知4区分(`KNOWN_TARGET_CATEGORIES`)のいずれかである場合のみ許可するよう是正。未知種別（「男子」等の部分文字列一致含む）は常に完全一致のみを試み、既存の正式行へ誤って寄せられないことを新規テスト4件で確認。
- NG-44: `setupRedirectUrl`/`activityRedirectUrl`（他の多数のエラーコードが共用する既存helper）は変更せず、form23_unsupported専用の最小URLビルダーを新設して業務値（targetCategory・projectName・団体名・代表者名）をURLから除去し、Spring標準FlashMap機構へ移動。実装中に「手動`response.sendRedirect()`経路ではFlashMapが自動保存されない」というSpringの挙動を発見し、`FlashMapManager.saveOutputFlashMap()`を明示呼び出しする方式へ修正。ダウンロード2経路の遅延例外catchに`response.reset()`を追加しxlsxヘッダを確実に取り消し。実HTTP・実302レスポンス・セッションCookie追跡・flash復元による入力保持を新規テスト2件で確認。
- NG-45: `ExcelExportService`にテスト専用同期フック`NG_45_TEST_HOOK`／`NG_40_TEST_HOOK`（本番は常にno-op）を新設し、CountDownLatch+ExecutorServiceで公開入口`buildAnnualPreview`/`exportAnnualClosingBook`自身の内部でのsnapshot一貫性（検査直後・生成前の競合コミットが生成結果に反映されないこと）を実スレッド並行実行・sleepなしで実証。
- `mvn test`289件成功（使い捨て隔離コンテナ`cc-ng4345-mysql`の合成データのみ、検証後削除済み、既存`budget-system-db-1`等への接続なし）。復元(NG-38)・提出ルール確定は引き続き対象外、配布禁止継続。

## Cycle46 NG-39 Take2 P4判定 NG

- `docs/handoff/P4_Rollback/cycle_46_furusato_form23_take2.md`。未知種別の部分一致による誤分類の可能性、Service例外時のxlsxヘッダとURLへの業務情報、実Service内部snapshotの実証を是正・検証。281件成功はCC報告、Dex独立再実行なし。復元NG-38も未完、配布禁止。

## Cycle46 NG-39是正Take2: NG-40〜42是正完了（Dex(P4)レビュー待ち）

- P3報告: `docs/handoff/P3_CC_to_Dex/cycle_46_furusato_form23_take2.md`。`app.version=v1.28→v1.29`。
- NG-40: `yearPreview`／`yearDownload`／`exportAnnual`の実際の生成呼び出し（`buildAnnualPreview`／`exportAnnualClosingBook`）自体もtry-catchで包み、早期preflightとの間の競合を同じ安全なredirectへ変換するよう是正。
- NG-41: `aggregateDecidedCostsByTypeAndCategory`の既知4区分フィルタを撤廃し、未設定・未知種別の決算額も様式2-3判定へ正しく含めるよう是正（副作用で前提が崩れた既存`Cycle46Take14RemainingAcceptanceTest`の1テストを、正しい挙動（区分3は原本に非例示行なし、決算額1円でも必ず安全停止）へ更新）。
- NG-42: 新規`Cycle46Furusato23ConcurrencyTest.java`でControllerとService呼び出し自体の競合検出・単一トランザクション内snapshot固定をNG-40とは別観点で実証。加えて使い捨て隔離環境2本（検証後削除済み）で実ブラウザから日本語案内・絞り込み条件保持・通常2-4〜2-6出力の非後退を目視確認。
- `mvn test`281件成功（使い捨て隔離コンテナの合成データのみ、検証後削除済み、既存`budget-system-db-1`等への接続なし）。復元(NG-38)・提出ルール確定は引き続き対象外、配布禁止継続。

## Cycle46 NG-39 P4判定 NG

- `docs/handoff/P4_Rollback/cycle_46_furusato_form23.md`。Controller早期検査後のService例外が未捕捉になる競合（NG-40）、未設定／未知種別の決算額が2-3判定から外れる可能性（NG-41）、snapshot・実ブラウザ実証不足（NG-42）。278件成功はCC報告、Dex未再実行。復元・帳票の受入未完、配布禁止。

## Cycle46 NG-39是正: ふるさと様式2-3安全停止 実装完了（Dex(P4)レビュー待ち）

- P3報告: `docs/handoff/P3_CC_to_Dex/cycle_46_furusato_form23.md`。`app.version=v1.27→v1.28`。
- 通番61（Dex(P2)契約）に基づき、`preflightForm23Compatibility`（専用例外`Form23UnsupportedSectionException`、金額非含有）を新設し、`populateForm23`/`writeForm23Section`/`findCategoryRow`と完全に同一ロジックを共有（二重定義解消のため集計・内示額マップ構築を共有ヘルパーへ抽出）。年度末出力の4経路（preview/download/legacy annual/Service内部最終防御）すべてに安全停止を追加し、URLには固定エラーコードのみ（活動名・種別名・金額は非含有）。
- 既存の潜在的ギャップとして`buildAnnualPreview`に`@Transactional(readOnly=true)`が欠落していたことを発見し、F4（同一snapshot要求）対応として追加した。
- 使い捨て隔離コンテナの合成データのみでF23-1〜F23-6を新規テスト6件で検証、既存の旧再現テスト1件を是正後の回帰確認へ更新。`mvn test`278件成功。既存`budget-system-db-1`等への接続なし、本番無変更を確認。
- 復元(NG-38)・提出ルール自体の確定（利用者確認待ち）は対象外、継続して配布禁止。

## Cycle46 復元再設計 Dex(P2)監査

- `docs/handoff/P2_Dex_to_CC/cycle_46_restore_integrity_revised.md`。Air案は隔離の方向性を評価するが、既存volume内消去・上書き、別版との共有volume・排他、検証証拠の限界が残り製品実装未承認。CCは通番61終了後、合成データだけの限定PoCと切替案の調査。暫定停止解除・配布禁止継続。

## Cycle46 安全な復元方式の再設計（NG-38）: Air(P1)改訂Blueprint完了

- Air(P1)改訂設計書を作成済み: `docs/handoff/P1_Air_Blueprint/cycle_46_restore_integrity_revised.md`（受領53対応）。
- 設計方針: 同一MySQL内スキーマ・`root`実行・正規表現依存・本番全DROPをすべて廃止。Stage 1（`--network none`・本番volume非マウント・非特権専用ユーザーの使い捨てMySQLコンテナで未知dumpを検証＋純粋テーブル/データのみ無害化再ダンプ）→ Stage 2（事前安全バックアップ自体の復元可能性を隔離検証）→ Stage 3（無害化済み再ダンプのみでクリーンvolume事前構築）→ Stage 4（既存volumeの物理退避後に切替・ヘルス確認）の4段階設計。TOCTOU防止・排他ロック・容量検査・外部メッセージ欠落フォールバック・段階別復旧マトリクスを定義。
- 並行作業: 通番61（CCによるふるさと2-3安全停止実装）は継続中。復元機能の実装はDex(P2)再監査承認まで着手禁止。配布禁止継続。

## Cycle46 帳票受入Take3 P4 限定的前進

- `docs/handoff/P4_Dex_Review/cycle_46_remaining_acceptance_take3.md`。2-4宿泊費の単一・複数活動テストは限定的前進。年度集計やプレビューを含む全反映先の検証は未完。272件成功はCC報告、Dex再実行なし。復元NG-38とNG-39は継続、配布禁止。

## Cycle46 残る受入試験 Take3: 様式2-4宿泊費の単一/複数活動検証完了（Dex(P4)レビュー待ち）

- P3報告: `docs/handoff/P3_CC_to_Dex/cycle_46_remaining_acceptance_take3.md`。`app.version=v1.26→v1.27`（新規テスト追加のみ、製品コード変更なし）。既存`budget-system-db-1`等への接続は行っていない。
- Take2 P4指摘1への対応: 様式2-6は宿泊費欄自体を持たない設計（Cycle38 Stage2確定仕様）のため、対象を様式2-4に切替え。単一活動での宿泊費合計・内訳セル一致、複数活動（左右2面）での宿泊費・交通費が活動ごとに混ざらないことを実HTTP/実Excelで実証。
- ふるさと2-3 NG-39の製品コード修正は通番61（Dex(P2)契約）へ移行。`mvn test`272件成功（既存270件+新規2件）。

## Cycle46 NG-39 P2監査完了

- `docs/handoff/P2_Dex_to_CC/cycle_46_furusato_form23.md`。ふるさと等の記載先不明時は誤出力せず日本語で安全停止。元の記入方法は利用者確認待ち。原本読み取りで対象結合領域を確認、Dex端末では日本語表示文字化け。CCは通番59の並行作業終了後に着手。復元NG-38は別途Air再設計待ち、配布禁止。

## Cycle46 帳票受入Take2 P4 NG → Air(P1)ふるさと2-3設計完了

- Air(P1)設計書を作成済み: `docs/handoff/P1_Air_Blueprint/cycle_46_furusato_form23.md`。
- 設計方針: 原本 `様式２－３` のふるさと欄（33行）は `例）少年男子` の1行のみ。根拠のない例示行上書き（CC案A）も金額欠落を招く書込み省略（CC案B）も不採用とし、年度末3経路（preview/download/legacy annual）のExcel生成前preflightで検出して日本語の理由・対処案内付きで安全停止する案Cを採用（決算のみ・内示のみ・複数種別・区分1絞り込み時の同年度ふるさと内示額混在を網羅、金額0と通常出力は非停止）。利用者確認3点を明記。
- 並行作業: 通番53（Air復元再設計）・通番59（CC残帳票受入）は継続中。配布禁止継続。

## Cycle46 残る受入試験 Take2: 合成データのみで完了（Dex(P4)レビュー待ち）

- P3報告: `docs/handoff/P3_CC_to_Dex/cycle_46_remaining_acceptance_take2.md`。`app.version=v1.25→v1.26`（新規テスト追加のみ、製品コード変更なし）。既存`budget-system-db-1`等への接続は行っていない。
- T2相当（複数参加者・公共交通機関・宿泊費）で様式2-6の個人別セル分離を実証。
- ふるさと(区分3)の既知カテゴリ内示額で年度末出力が未捕捉のHTTP 500になることを自動テストで再現し、根本原因（区分2のhasTopData救済が区分3には及んでいない）を確定。製品コード修正は案A/案Bの2案を整理してDex/Airへ判断依頼、実装はしていない。

## Cycle46 復元暫定停止 Take2 P4

- `docs/handoff/P4_Dex_Review/cycle_46_restore_integrity_take2.md`。暫定停止の限定的な隔離検証はCC報告上前進。完全な復元は未実装・配布禁止。前回SELECT先は開発PC常設DBとCCが報告、指示した隔離境界外の読取であり、以後は既存DBへの読取も禁止。利用者PCのデータ状況とは区別する。Dexは独立再実行なし。

## Cycle46 復元暫定停止 Take2: 隔離実証補完・環境確認完了（Dex(P4)レビュー待ち）

- P3報告: `docs/handoff/P3_CC_to_Dex/cycle_46_restore_integrity_take2.md`。コード変更なし（`v1.25`のまま、検証のみ）。
- 隔離環境でG1（空/破損/旧版相当/新版相当の4dump＋directスクリプト＋キャンセル）・G2（バックアップ非後退）・G3（通し試験）を実施し、全ケースで停止・app継続・DB不変・本番無変更を確認。
- ふるさと調査（通番52関連）の接続先は`budget-system-db-1`（唯一の常設環境、2026-08-14から稼働）と確認・報告。権限・SQL範囲・読取のみの根拠も記載。以後この既存DBへの追加アクセスは停止。

## Cycle46 復元暫定停止 P4: 受入未完

- `docs/handoff/P4_Rollback/cycle_46_restore_integrity.md`。BAT・スクリプトの暫定遮断はコード上確認、隔離実証の網羅・通常経路非後退は未完。安全な復元は未実装、配布禁止。関連報告の「本番DB SELECT」の対象環境は未特定で、CCに範囲・権限・読取のみの根拠を確認。利用者実機の状態とは断定しない。

## Cycle46 復元整合性: 暫定安全停止 実装完了（Dex(P4)レビュー待ち）

- P3報告: `docs/handoff/P3_CC_to_Dex/cycle_46_restore_integrity.md`、関連調査: `docs/handoff/P3_CC_to_Dex/cycle_46_furusato_category_investigation.md`。`app.version=v1.24→v1.25`。
- `scripts/db-restore.sh`と`データを復元.bat`に、実際の復元を止める暫定停止を実装。隔離使い捨てコンテナで動作確認済み、本番は無変更。
- 安全な復元方式そのものは未実装（Air再設計・Dex再監査待ち）。詳細は上記P3報告を参照。

## Cycle46 復元整合性 P2・Take14 P4

- `docs/handoff/P2_Dex_to_CC/cycle_46_restore_integrity.md`。Air案の隔離検証は方向性採用、rootによるdump読込・正規表現だけの隔離・検証後の本番全DROPは未承認。CCは暫定安全停止と安全な復元方式の調査を進め、復元機能完了や配布可能とはしない。
- `docs/handoff/P4_Dex_Review/cycle_46_remaining_acceptance.md`。Take14の2-6通常例・ふるさとAE17に限定して前進。既存ふるさとカテゴリの年度出力停止は仕様・影響を追加調査。CC報告の268件はDex未再実行。配布禁止。

## Cycle46 Take14: 安全な範囲の残受入試験完了（Dex(P4)レビュー待ち）

- Take14 P3報告: `docs/handoff/P3_CC_to_Dex/cycle_46_remaining_acceptance.md`。`app.version=v1.23→v1.24`。復元・DB構造・製品コードの修正は一切行っていない（Air→Dex(P2)の事前監査待ちを維持）。(1)様式2-6通常ケース(燃料>0円+高速>0円)で実HTTP保存→実HTTP出力(`/export/download`,2-6)→実Excelで、個人別旅費セル・合計セルがいずれも交通費のみ(9720円)で有料道路代(7500円)を含まないことを実証。(2)年度末総括「様式２－２」のAE17(='様式２－２－１（ふるさと）'!J16)を、区分3(ふるさと)のデータをMapper直接投入(区分3の新規活動は既存制約で実HTTP保存不可、出力側は実HTTP+実Excel)→実HTTP(`/activity/export/annual`,budgetTypeId=3)出力→実Excel数式評価で検証し、17,220円の一致を確認(Take13のQ17(区分1)に続き区分3も検証)。X17(区分2)は既存の`UnsupportedBudgetTypeFormException`設計により新規活動到達不可のため対象外。T2〜T5・2-2-1他費目・2-3/2-5/2-7個別セル・NG-28 snapshot網羅・T7/T9配布ZIP実物は未着手。`mvn test`268件成功。

## Cycle46 Take13 P4判定 NG（重大な復元不具合）→ Air(P1)復元整合性設計完了

- Air(P1)設計書を作成済み: `docs/handoff/P1_Air_Blueprint/cycle_46_restore_integrity.md`。
- 設計方針: 案A（隔離ステージングDBでの全量ロード＋完全性/FK/世代/脱出防止検証 → 本番DB全オブジェクトのクリーン置換）を一次防御とし、`LEGACY_UNCONFIRMED`＋子行矛盾・孤児行のアプリ側安全停止を二次防御とする。既存・新規バックアップ形式は壊さない。旧版アプリ復帰は未証明・対象外。
- 並行作業: 通番48（CCによる独立した残受入試験・根拠整理）は継続中。コード・DB・復元BATの修正はDex(P2)承認まで着手禁止。配布禁止継続。

## Cycle 46: 有料道路代の入力・帳票集計（Take13完了・Take13 P4レビュー待ち）

- Take13 P3報告: `docs/handoff/P3_CC_to_Dex/cycle_46_toll_expense_take13.md`。`app.version=v1.22→v1.23`。**T8最重要ケース（危険を実証）**: 旧commit(`3872158`、toll機能導入直前)から実ソースを取得し隔離環境(network/volume名を明示的に別名化、`docker compose config`で本番参照ゼロを事前確認)で旧版アプリを起動→実HTTPでtollなし活動を保存→実際の`db-dump.sh`で真の旧版バックアップを取得→同一DB volume上でアプリだけ現行版へ差し替え(実アップグレード経路)→実HTTPでtoll付き活動を追加保存→実配布「データを復元.bat」本体で旧版バックアップを復元、という手順を実施した結果、**`expense_tolls`テーブルは旧dumpに存在しないため復元処理の対象外のまま残存し、復元後にAUTO_INCREMENTが旧dump時点の値へ戻ることで、全く無関係な新規活動(toll入力なし)がIDの偶然の再利用により孤立していた旧toll行(9999円)を無断で引き継いで表示される**ことを実データで再現・確認した。既存の未確認高速代の安全停止(LEGACY_UNCONFIRMEDのみ検査)はこの誤結合を検知しない。事前安全バックアップでの復旧、および安全バックアップ失敗時に復元が一切進行しないことは同一シナリオで確認済み。**危険が実証されたため実装は変更せず、Air(P1)設計→Dex(P2)事前監査を経てから是正着手する方針。**T1/T6は、年度末総括「様式２－２」のシート間参照数式(Q17='様式２－２－１(選手強化費)'!J16 等→J17=SUM(Q17:AK18))を実HTTP保存→実HTTP(`/activity/export/annual`)出力→実Excel数式評価で検証し、17,220円の一致を確認(legacy単独2-2との区別を明記)。隔離環境・イメージ・ディレクトリは検証後に完全削除し、本番(`budget-system-app-1`/`-db-1`/`budget-pilot-net`/`budget-pilot-db-data`)は無停止・無変更。T2〜T5、様式2-2-1他費目・2-3・2-5・2-7の個別セル照合、NG-28 snapshot網羅、T7/T9(配布ZIP実物)、燃料ありケースの2-6実Excel検証は未着手。`mvn test`266件成功。Dexの独立実行試験なし。配布不可。

## Cycle46 Take12 P4判定 受入未完

- `docs/handoff/P4_Rollback/cycle_46_toll_expense_take12.md`。報告された復元は新版dump→新版DBであり、既存高速明細入り新版DBへの旧dump復元と子表残存・誤紐付けは未検証。legacy単独2-2の試験は年度総括2-2の参照数式検証ではない。旧版復帰・帳票受入・snapshot・配布実体も未完。265件成功はCC報告、Dex独立再実行なし。配布不可。

## Cycle 46: 有料道路代の入力・帳票集計（Take12完了・Take12 P4レビュー待ち）

- Take12 P3報告: `docs/handoff/P3_CC_to_Dex/cycle_46_toll_expense_take12.md`。`app.version=v1.21→v1.22`。NG-36/T8は、Take11で拒否された`docker compose up -d --build`を、コピーした`compose.yaml`のnetwork/volume名を明示的に書き換えて真に隔離（`docker compose config`で本番`budget-pilot-*`への参照ゼロを事前確認）した上で再実行し、分類器にも拒否されず完了。実際の高速明細子行入りデータを実HTTPで保存→実際の`db-dump.sh`でバックアップ取得→現状DBを意図的に改ざん・削除・追加項目で乖離→実配布`データを復元.bat`本体を最後まで実プロセス実行→事前安全バックアップ自動作成・追加項目の消失・高速明細2行の正確な復元（ID込み）・アプリ自動再起動・実HTTPでの復元後表示までを確認した。隔離資産は全削除、本番(`budget-system-app-1`/`budget-system-db-1`/`budget-pilot-net`/`budget-pilot-db-data`)は無停止・無変更。T1/T6は様式2-4に加え様式2-2でも実HTTP→実xlsxで17,220円の一致を確認。様式2-6が有料道路代を含めない仕様であることもコードで再確認したが、これは既存の「燃料0円・高速のみ」未確定事項に直結する既知の設計境界であり新規欠陥ではない。旧版ロールバック試行、様式2-2-1/2-3/2-5/2-7の個別セル照合、T2〜T5、NG-28のsnapshot網羅、T7/T9(配布ZIP実物)は未着手。`mvn test`265件成功。Dexの独立実行試験なし。配布不可。

## Cycle46 Take11 P4判定 受入未完

- `docs/handoff/P4_Rollback/cycle_46_toll_expense_take11.md`。ディレクトリ名変更のみでは明示名の既存volume/networkを隔離できないため、その構成での起動・復元は禁止。分類器拒否は迂回せず、隔離設定と正規権限を確認。帳票・復元・snapshot試験は未完。264件成功はCC報告、Dex独立再実行なし。配布不可。

## Cycle 46: 有料道路代の入力・帳票集計（Take11 P4レビュー待ち）

- Take11 P3報告: `docs/handoff/P3_CC_to_Dex/cycle_46_toll_expense_take11.md`。`app.version=v1.20→v1.21`（テストコード追加）。NG-35はAのcommit後・応答前にBが割込む第二の順序を実HTTP3本の自動テストで再現し、単独削除・一括削除とも安全停止、割込みなし時は正常削除も確認。NG-36/T8は実配布`データを復元.bat`本体を本物のpilotスタックに触れず隔離実行しようとしたが、隔離用`docker compose up -d --build`が自動モード安全分類器に拒否され未完了（権限についてDex/Kazumaxへ相談）。旧版ロールバック試行も未着手、「旧版へ戻せる」との案内はしない。T1/T6は様式2-4交通費セル1件を実HTTP保存→実HTTP出力→実Excel数式評価→独立計算(17,220円)と一致で実証したが、他帳票・印刷目視は未着手。`mvn test`264件成功（mysql:8.4.11、使い捨てDBコンテナ、本番DB無変更）。Dexの独立実行試験なし。配布不可。

## Cycle46 Take10 P4判定 受入未完

- `docs/handoff/P4_Rollback/cycle_46_toll_expense_take10.md`。CC報告上の実ブラウザ・MySQL8.4.11・合成旧バックアップ復元は前進。commit後・応答前の割込みと削除、既存高速明細入りDBへの実復元、旧版復帰、T1〜T6、出力snapshotは未達。Dex独立再実行なし、配布不可。燃料0円・高速のみは利用者確認待ち。

## Cycle 46: 有料道路代の入力・帳票集計（Take10 P4レビュー待ち）

- Take10 P3報告: `docs/handoff/P3_CC_to_Dex/cycle_46_toll_expense_take10.md`。コード変更なし（検証のみ、`app.version=v1.20`のまま）。NG-35は実ブラウザ2タブ・実HTTP・実DBでB実HTTP保存→A古い版での実トグル409/実削除delete_conflict/再読込後の正常系まで実証完了（「トグル更新後・応答前の割込み」という第二の順序はService層のCAS実装により物理的に再現不可、Dexへ確認依頼）。NG-36は実デプロイのMySQL8.4.11（compose.yaml確認済み）に対し`mvn test`260件成功を実証、サポート対象を明記。NG-37はT8（過去配布版schema.sql・合成データでの旧バックアップ復元/途中中断後再起動/新版バックアップ復元いずれも実Docker/実アプリで実証）が完了。T1・T6（実Excel数式評価・印刷目視）・T2〜T5の実HTTP版確認は未着手、次Takeへ繰越。Dexの独立実行試験なし。配布不可。

## Cycle 46: Take9 P4判定 受入未完

- `docs/handoff/P4_Rollback/cycle_46_toll_expense_take9.md`。版付き印刷トグル・DB定義照合は前進したが、競合の両順序・画面と削除の実証、実HTTP/Excel/移行復元・出力snapshot受入が未完。CC報告の260件成功はDex未再実行。配布不可。燃料0円・高速のみは利用者確認待ち。

## Cycle 46: 有料道路代の入力・帳票集計（Take9 P4レビュー待ち）

- Take9 P3報告: `docs/handoff/P3_CC_to_Dex/cycle_46_toll_expense_take9.md`。NG-35（印刷状態1件AJAXトグルに版照合付きupdatePrintedStatusWithVersionCheckを新設、別画面の未確認更新を無条件採用しないことを2物理トランザクションの順序制御試験＋実HTTP統合テストで実証）・NG-36（edit_version互換判定にCOLUMN_DEFAULT='0'と既存値非負チェックを追加、DEFAULT99/なし/NULL許容/UNSIGNED/負値混在を実DBで安全停止確認）を是正・検証。NG-37はTestRestTemplateによる実HTTP統合テスト基盤を初導入したが、Dex指示の(2)実HTTP各出力・実Excel数式評価、(3)DB移行ドリル、(4)snapshot試験は未着手、継続。`mvn test`260件成功（使い捨てDBコンテナ、本番DB無変更）。`app.version=v1.20`。Dexの独立実行試験なし。配布不可。

## Cycle 46: Take8 P4判定 NG

- `docs/handoff/P4_Rollback/cycle_46_toll_expense_take8.md`。印刷状態トグルで別画面の未確認更新版を削除用に採用し得る問題（NG-35）、DB既定値・既存値の契約照合（NG-36）、出力snapshot・T1〜T6/T8・移行復元の未完了（NG-37）をCCが是正・検証する。CC報告の250件成功は未独立再実行。配布不可。燃料0円・高速のみは利用者確認待ち。

## Cycle 46: 有料道路代の入力・帳票集計（Take8 P4レビュー待ち）

- Take8 P3報告: `docs/handoff/P3_CC_to_Dex/cycle_46_toll_expense_take8.md`。NG-31（印刷状態トグル後の版をdata-edit-version属性でJS同期、削除時の版ずれを解消）・NG-32（一括削除のMap変換廃止、重複ID/null/件数不一致を一切削除前に拒否）・NG-33（edit_version互換判定をCOLUMN_TYPE='int'へ強化しUNSIGNED検出、COLUMN_DEFAULT非対象の理由を明文化）を是正・検証。NG-34は様式2-7のセル単位の原本突合・印刷範囲・複数活動分割生成を検証したが、T1〜T6/T8の実HTTP/実Excel数式評価/DB移行ドリル全体は未実施、継続。`mvn test`250件成功（使い捨てDBコンテナ、本番DB無変更）。`app.version=v1.19`。Dexの独立実行試験なし。配布不可。

## Cycle 46: 有料道路代の入力・帳票集計（Take7 P4 NG）

- Take7 Dex(P4) NG: `docs/handoff/P4_Rollback/cycle_46_toll_expense_take7.md`。2-7追加と版付き削除等はコードで確認したが、印刷状態切替後の版ずれ、一括削除の重複入力、DB定義互換性の不足、実HTTP/Excel/移行復元・snapshot証拠が残る。Dex独立実行試験なし、配布不可。

- Take7 P3報告: `docs/handoff/P3_CC_to_Dex/cycle_46_toll_expense_take7.md`。NG-26（toll空欄化による黙示削除・削除指定矛盾の保護）・NG-27（削除の単独/一括edit_version版照合、実テストでROLLBACK実証）・NG-29（schema.sql毎起動MODIFY COLUMN廃止、ADD/no-op/安全停止の3分岐へ是正し実DBで検証）・NG-30（様式2-7を活動ごとの一式出力にも追加・検証）を是正。NG-28はMySQL REPEATABLE READのsnapshot保証をインフラレベルで実証し、saveProjectData死に経路を削除してprivate化したが、ExcelExportService各エントリポイント内部の経路別実証は未実施。NG-30のT1〜T6/T8（実HTTP・実Excel数式評価・DB移行ドリル）は未実施、継続。`mvn test`244件成功（使い捨てDBコンテナ、本番DB無変更）。`app.version=v1.18`。Dexの独立実行試験なし。配布不可。

## Cycle 46: 有料道路代の入力・帳票集計（Take6 P4 NG）

- Take6 Dex(P4) NG: `docs/handoff/P4_Rollback/cycle_46_toll_expense_take6.md`。toll IDの追加は前進だが既存明細の空欄化・削除ID矛盾、古い版からの削除、snapshot/直接Service未証明、毎起動MODIFY COLUMN、2-7と移行/復元・帳票検証の未実施を一束で是正。Dex独立実行試験なし、配布不可。

- Take6 P3報告: `docs/handoff/P3_CC_to_Dex/cycle_46_toll_expense_take6.md`。NG-22（toll明細個別の安定ID/所有/元状態検証、deletedTollIds新設）を是正・検証。NG-23は複製(duplicateProject)の単一トランザクション化、Excel出力エントリポイントへの@Transactional(readOnly=true)によるpreflight/生成の同一スナップショット化、ConcurrentEditConflictExceptionの入力保持型再表示への是正を実施。delete系・saveProjectData直接オーバーロードは分析のみ（コード変更なし、妥当性をDexへ確認依頼）。NG-24は列の型安全性チェックのみ是正、移行・復元の隔離環境実証は未実施。NG-25（様式2-7・T1〜T6/T8）は未着手、継続。`mvn test`232件成功（使い捨てDBコンテナ、本番DB無変更）。`app.version=v1.17`。Dexの独立実行試験なし。配布不可。

## Cycle 46: 有料道路代の入力・帳票集計（Take5 P4 NG）

- Take5 Dex(P4) NG: `docs/handoff/P4_Rollback/cycle_46_toll_expense_take5.md`。親expense IDと活動版だけではtoll部分欠落を検出できない。活動単位version自体は全writer・出力整合を保証すれば許容可能だが、削除/複製/直接Service/移行・復元は未証明。2-7通常一式・必須試験も未完。Dex独立実行試験なし、配布不可。

- Take5 P3報告: `docs/handoff/P3_CC_to_Dex/cycle_46_toll_expense_take5.md`。NG-18（参加者・経費・明細の安定ID/所有/元状態の検証強化、既存経費idの欠落・横取り・詐称を安全停止）・NG-19（`projects.edit_version`による楽観的ロック、Dex契約の方式B準拠、2物理トランザクション同時保存試験で成功1・競合1を確認）を是正・検証。NG-20（様式2-7の活動ごと一式出力）・NG-21（T1〜T6/T8の実HTTP・実Excel・バックアップ復元検証）は時間の制約で未着手、根拠を明示して次Takeへ繰越。tolls個別追跡の省略・projects単位版での代替の妥当性はDexへ確認依頼。`mvn test`226件成功（使い捨てDBコンテナ、本番DB無変更）。`app.version=v1.16`。Dexの独立実行試験なし。配布不可。

## Cycle 46: 有料道路代の入力・帳票集計（Take4 P4 NG）

- Take4 Dex(P4) NG: `docs/handoff/P4_Rollback/cycle_46_toll_expense_take4.md`。参加者集合保護は改善されたが、保存済み経費・高速明細の欠落による消失リスク、同時編集と出力の整合、2-7通常一式の未実装、必須試験未達が残る。競合対策は `docs/handoff/P2_Dex_to_CC/cycle_46_concurrency_contract.md` で条件付き事前承認。Dex独立実行試験なし、配布不可。

- **Kazumax確定（2026-12-24）**: 様式2-7は年度末に加え、活動ごとの一式出力にも含める。原本の台紙を維持し、必要枚数・印刷順・添付ページ番号の扱いを検証する。Take4時点の実装は未確認。燃料代0円・高速代のみの人の2-6記載方法は利用者に確認中であり、回答までは対象出力の安全停止を維持する。

- Take4 P3報告: `docs/handoff/P3_CC_to_Dex/cycle_46_toll_expense_take4.md`。NG-14（明示削除ID`deletedParticipantIds`をbaselineと別経路で検証し「現在行集合＝送信された既存行＋明示削除行」の一致を要求、missing基準は既存活動で安全停止）・NG-16（判定を`hasAnyCost()`全体ゼロから交通費単体ゼロへ変更）・NG-17（未知transportMethodを安全側=未確認扱いへ、年度setupの案内文言追加、overflow例外の一括案内）を是正。NG-15はDB変更を実装せず、既存スキーマでの行ロック案(A)とバージョン列追加案(B)をDexへ比較提示しP2承認待ち。NG-13（T1〜T6/T8）は今回の指示範囲外として未着手。`mvn test`全217件成功。`app.version=v1.15`。Dexの独立実行試験なし。配布不可。
- Take3 P4判定NG: `docs/handoff/P4_Rollback/cycle_46_toll_expense_take3.md`。baseline照合では行欠落と明示削除を区別できず、原子的な競合対策は未完。高速のみ＋宿泊ありの2-6安全停止、未知手段、年度setupの停止案内も是正。DB変更案はDex事前監査必須。Dexの独立実行試験なし、配布不可。

- Take3 P3報告: `docs/handoff/P3_CC_to_Dex/cycle_46_toll_expense_take3.md`。NG-9〜12是正済み、NG-13は根拠表で未実施項目を明示。DBスキーマ変更が前提のNG-11残課題（バージョン列等）は未着手。`app.version=v1.14`。Dexの独立実行試験なし。配布不可。
- Take2 P4判定NG: `docs/handoff/P4_Rollback/cycle_46_toll_expense_take2.md`。高速代のみの2-6が未確認扱いとならず黙って除外、金額飽和、部分欠落・同時競合、未確認プレビュー、2-7と試験証拠の未達を是正。Dexの独立実行試験なし。配布不可。

- Dex(P4)判定NG(Take1): `docs/handoff/P4_Rollback/cycle_46_toll_expense.md`。NG-1〜8（未確認の旧金額が2-6単独で出力できる、参加者と経費明細の紐付け・状態保護、未確認0/NULL、プレビュー、空欄と0、数値overflow、方向、2-7と承認内容の不一致、検証不足・版数）を一束で是正しTake2として提出。
- **Take2状態**: NG-1〜6・NG-8は是正済み。NG-7（様式2-7を通常一式に含めるか）は**Kazumaxの判断待ちのため未実装、推測せず停止して報告**（2-6「高速代のみ(燃料0円)」の扱いが未確定な間は、個別許可ではなく2-6の全出力経路を安全停止する形で対応）。詳細・テスト証拠は`docs/handoff/P3_CC_to_Dex/cycle_46_toll_expense_take2.md`参照。`app.version=v1.13`。
- 利用者確認待ち（Take2でも未解消、Dex経由でKazumaxへ転送依頼）: (1) 燃料代0円で高速代のみの人を2-6に0円で記載するか、記載しないか。(2) 通常出力一式に様式2-7（領収書台紙）を毎回含めるか、現状どおり2-6のみで統一するか。いずれも確定まで該当出力は安全停止・未実装のまま。ZIP配布不可。

- Dex(P2)監査: `docs/handoff/P2_Dex_to_CC/cycle_46_toll_expense.md`。Kazumaxが判断A〜Eを「全部おすすめでOK」（Air推奨案を全採用）と回答し、フル実装プロセスが解禁された。
- Air(P1)設計書: `docs/handoff/P1_Air_Blueprint/cycle_46_toll_expense.md`。
- **Take1状態**: 新規子テーブル`expense_tolls`＋`expenses.toll_status`/`toll_confirmed_at`を実装。様式2-6は燃料代のみ、様式2-4/2-2-1/2-2/2-3・画面集計（活動一覧／ダッシュボード／出力プレビュー、実装中に自力発見した漏れを含む）は燃料代＋有料道路代を1回だけ合算。旧データ（LEGACY_UNCONFIRMED）への未確認追加はサーバー側で拒否・ロールバック、対象帳票は生成前に安全停止。実機検証（ブラウザ、実xlsxのセル値解析）、自動テスト2ファイル計20ケース（使い捨てDBコンテナ、本番相当DBは無変更）、バックアップ/復元スクリプトの整合性検証（隔離環境）を実施。
- **P1設計書**: `docs/handoff/P1_Air_Blueprint/cycle_46_toll_expense.md`
- **P2指示書**: `docs/handoff/P2_Dex_to_CC/cycle_46_toll_expense.md`
- **P3報告(Take1)**: `docs/handoff/P3_CC_to_Dex/cycle_46_toll_expense.md`
- **P4差し戻し(Take1)**: `docs/handoff/P4_Rollback/cycle_46_toll_expense.md`
- **P3報告(Take2)**: `docs/handoff/P3_CC_to_Dex/cycle_46_toll_expense_take2.md`
- **次担当**: Dex(P4)。Take2のP4再レビュー、およびNG-7・2-6高速代のみの扱いについてKazumaxへの確認転送を依頼。

> **共通マニュアル大掃除（2026-08-31）完了**
> `manuals/WORKFLOW_RULES.md` と `docs/handoff/WORKFLOW_RULES.md` を廃止。必要な共通要点は軽量化した `AGENTS.md` / `manuals/STARTUP_CHECKLIST.md` へ、当プロジェクトの引き継ぎ・復旧・Git安全ルールは `docs/PROJECT_RULES.md` へ統合した。共通テンプレートと同期スクリプトを更新し、3プロジェクトへの同期も確認済み。実行記録: `docs/handoff/manual_consolidation_execution_20260831.md`。

> **2026-08-14 P4更新 — Cycle 36 Take3: OK**
> legacy 3経路のコピー名はExcel生成前に302 `error=non_official_name` で停止し、年度2経路の責任者未設定テストも網羅済み。画面版番号は `v1.00` へ更新し、初見利用者チェックリストDOCXを準備済み。現在はこのPCでの確認待ち。ZIP作成・同梱・展開試験は、確認合格後にのみ行う。

> **Kazumax相談用の全体像**: `docs/handoff/KAZUMAX_PROJECT_ROADMAP.md` に、いま・次・その次の進め方とAir/Dex/CCの役割をまとめた。技術的な正本は各Cycleのhandoffを優先する。

## Cycle 39: ふるさと新原本対応（P4 OK・軽いExcel確認待ち）

- **状態**: P4 NG指摘2件を是正。(1) アプリ内ふるさと2-4テンプレートの`xl/drawings/drawing2.xml`から、公式原本にない印刷範囲外楕円4個(col=38, id=2-5)をXML要素単位で除去し、実測どおり選択丸6個のみに一致することを確認。選手強化費2-4・外部公式原本には触れていない。(2) `ExcelExportServiceCycle39Test`へ`@Transactional`を付与し、区分3・`訪問`の新規保存（`ProjectService.saveProject()`実呼び出し）→ふるさと2-4出力までを実データE2Eで検証（成年男子/少年女子の男女振り分け、超過費目の安全停止を含む）。テスト終了時に自動ロールバックされ、Docker pilot DBへコミットされないことをテスト後に直接確認済み。mvn test全件成功。`app.version=v1.05`。
- **P1設計書**: `docs/handoff/P1_Air_Blueprint/cycle_39_furusato_template_alignment.md`
- **P2指示書**: `docs/handoff/P2_Dex_to_CC/cycle_39_furusato_template_alignment.md`
- **P3報告(Take1)**: `docs/handoff/P3_CC_to_Dex/cycle_39_furusato_template_alignment.md`
- **P4差し戻し**: `docs/handoff/P4_Rollback/cycle_39_furusato_template_alignment.md`
- **P3報告(Take2)**: `docs/handoff/P3_CC_to_Dex/cycle_39_furusato_template_alignment_take2.md`
- **P4レビュー(Take2)**: `docs/handoff/P4_Dex_Review/cycle_39_furusato_template_alignment_take2.md`
- **次担当**: Kazumax。Cycle38とまとめてExcelの軽い目視確認後、最終統合判断。

## Cycle 38: 新原本移行・ガソリン単価18円（Stage2 Take2・P4 OK）

- **状態**: Stage1はTake2(commit `e28f2e5`)でDex(P4) OK。Stage2（新Excel原本12シートへの全面移行）を実装。選手強化費2-4の選択丸12個を、Kazumaxが追加保存した最新公式原本から実測・機械移植して復元した（Take2）。座標は新規計算せず移植元のまま。mvn test全148件成功。`app.version=v1.03`。**区分2/3の新規入力・出力有効化、配布ZIP作成は、区分別2-4対応をP4 OKとするまで引き続き禁止。** 追加監査（トップチーム／ふるさとの2-4誤出力、ふるさと`訪問`未対応）の詳細は `docs/handoff/P4_Dex_Review/cycle_38_template_delta_audit_20260831.md`、対応はCycle 39で実施。
- **P3報告(Stage2)**: `docs/handoff/P3_CC_to_Dex/cycle_38_official_template_migration_stage2.md`
- **P4差し戻し(Stage2 Take2)**: `docs/handoff/P4_Rollback/cycle_38_official_template_migration_stage2.md`
- **P3報告(Stage2 Take2)**: `docs/handoff/P3_CC_to_Dex/cycle_38_official_template_migration_stage2_take2.md`
- **P4レビュー(Stage2 Take2)**: `docs/handoff/P4_Dex_Review/cycle_38_official_template_migration_stage2_take2.md`
- **次担当**: Kazumax。Cycle39とまとめて選択丸の軽いExcel目視確認。

## Cycle 37: UIと年度末出力の安全停止（P4 OK・配布ZIP再作成済み・Kazumax実機確認待ち）

- **状態**: Dex(P2)承認の指示書に従い実装、実機動作確認済み。Kazumax指示で配布ZIP再作成済み。
- **ZIP報告**: `docs/handoff/P3_CC_to_Dex/delivery_zip_v1_00_recreation.md`
- **次担当**: Kazumax。Docker初回起動試験・Explorer展開・チェックリストDOCXの実機確認。

## Cycle 40後 厳重監査: Cycle 41で是正済み（P4 OK・軽いExcel確認待ち）

- **状態**: CCの修正なし読み取り専用監査で発見した2件を、Dex(P4)が公式原本とアプリ内テンプレートで独立再照合し確定した。(NG-1) 選手強化費2-4のD11/U11は原本の2改行文字列を失い、原本にない`□`を含む。(NG-2) `drawing1.xml`に原本にないcol38,row6/8の楕円4個が残り、既存削除処理の対象外。金額・DB・保存・選択丸12個の選択ロジックは監査上OK。テンプレート限定の是正をAir(P1)で設計し、完全プロセスへ戻す。
- **P1設計書**: `docs/handoff/P1_Air_Blueprint/cycle_40_ui_physical_lock.md`
- **P2指示書**: `docs/handoff/P2_Dex_to_CC/cycle_40_ui_physical_lock.md`
- **P3報告(Take1)**: `docs/handoff/P3_CC_to_Dex/cycle_40_ui_physical_lock.md`
- **P4差し戻し**: `docs/handoff/P4_Rollback/cycle_40_ui_physical_lock.md`
- **P3報告(Take2)**: `docs/handoff/P3_CC_to_Dex/cycle_40_ui_physical_lock_take2.md`
- **P4レビュー(Take2)**: `docs/handoff/P4_Dex_Review/cycle_40_ui_physical_lock_take2.md`
- **CC厳重監査指示**: `docs/handoff/P2_Dex_to_CC/cycle_40_post_p4_strict_original_audit.md`
- **P3厳重監査報告**: `docs/handoff/P3_CC_to_Dex/cycle_40_post_p4_strict_original_audit.md`
- **P4差し戻し**: `docs/handoff/P4_Rollback/cycle_40_post_p4_strict_original_audit.md`
- **次担当**: Kazumax。Cycle 41の軽いExcel目視確認を行う。

## v1.1 更新方式（Dex(P2)結論・Kazumax判断待ち）

- **状態**: Airの更新相談を技術監査し、通常ZIPを旧フォルダーへ手作業で上書きする案は不採用とした。新ZIPを別フォルダーへ展開し、更新専用バッチが旧版をバックアップ→通常停止→`.env`とバックアップを安全に引継ぎ→新版を起動する「横並び更新」を推奨する。固定Docker volume（`budget-pilot-db-data`）のため、新フォルダーを先に通常起動するとダミー`.env`と既存DB認証が不一致になる点、および旧新同時起動の競合を必ず防ぐ。
- **Dex回答**: `docs/handoff/P2_Dex_Instructions/v1_1_update_strategy_response.md`
- **次の判断**: Kazumaxが方式を了承後、Air(P1)が更新ZIP／更新バッチのBlueprintを作成し、危険領域の完全プロセスへ進む。

## Cycle 41: 選手強化費様式2-4 原本一致是正（Take2・P4 OK・軽いExcel確認待ち）

- **状態**: P4差し戻しNG2件（実生成帳票E2EでU11未検証／余剰楕円検査がrow6-9限定でP2必須のrow6-17全体を見ていない）を、`ExcelExportServiceCycle41Test.java`のみの修正で是正。テンプレート・`ExcelExportService`本体・DB・保存・金額計算・他のテストは無変更。実際に生成した出力ブックでU11もD11と同じ原本一致文字列（`\n\n`区切り・`□`不在）であることを確認し、余剰楕円検査をcol37-39・row6-17全体へ拡張（row6-9=今回除去した4個、row10-17=既存pruneStrayEllipses24が削除する想定8個）して0個であることを確認。テスト後にDBを直接確認しロールバックを確認済み。mvn test全件成功。`app.version=v1.08`（テストコード変更に伴い更新）。
- **P1設計書**: `docs/handoff/P1_Air_Blueprint/cycle_41_strict_original_audit_fix.md`
- **P2指示書**: `docs/handoff/P2_Dex_to_CC/cycle_41_strict_original_audit_fix.md`
- **P3報告(Take1)**: `docs/handoff/P3_CC_to_Dex/cycle_41_strict_original_audit_fix.md`
- **P4差し戻し**: `docs/handoff/P4_Rollback/cycle_41_strict_original_audit_fix.md`
- **P3報告(Take2)**: `docs/handoff/P3_CC_to_Dex/cycle_41_strict_original_audit_fix_take2.md`
- **P4レビュー(Take2)**: `docs/handoff/P4_Dex_Review/cycle_41_strict_original_audit_fix_take2.md`
- **次担当**: Kazumax。様式2-4の見出しと選択丸をExcelで軽く目視確認する。

## Cycle 42: 新原本の競技名・団体名空欄是正（P4 OK・軽いExcel確認待ち）

- **状態**: P2確定の5セル（様式2-3 V1、選手強化費2-4 A4、ふるさと2-4/様式2-5 D5、様式2-6 G5）へ、旧原本(`e8b69e4^`)実測値をそのまま`writeSafe()`で書込み。定数3個で一元管理。A4は左右共有のためシート生成ごとに1回だけ書く設計。実生成Excelでの5セル完全一致検査＋対象外回帰（トップチーム2-4の安全停止維持、様式2-7の空欄複製維持）を新規テスト7件で確認、全PASS。**Docker全体実行で無関係な既存失敗1件を検出**（`ExcelExportServiceTest.annualClosingBook_form24to26_printSettingsUnchangedByHotfix`、FORM_26のscale期待値89 vs 実装92の不一致）。Cycle 42適用前のベースラインでも同一失敗が再現することを確認済みで、今回の変更が原因ではない。Cycle 42のスコープ外のためCCは修正せず、Dexへ切り分け・対応方針の判断を依頼。`app.version=v1.09`。
- **P1設計書**: `docs/handoff/P1_Air_Blueprint/cycle_42_template_identity_blanks.md`
- **P2指示書**: `docs/handoff/P2_Dex_to_CC/cycle_42_template_identity_blanks.md`
- **P3報告**: `docs/handoff/P3_CC_to_Dex/cycle_42_template_identity_blanks.md`
- **P4判定**: 機能実装はOK。新原本の様式2-6は実測92%であり、89%を期待する既存テストがCycle38以前のまま残っていることをDexが独立確認した。実装を89%へ戻すのではなく、Cycle43でテスト期待値を92%へ是正して全件成功へ戻す。詳細: `docs/handoff/P4_Dex_Review/cycle_42_template_identity_blanks.md`。
- **次担当**: Air(P1)。Cycle43の「様式2-6印刷倍率テスト期待値是正」Blueprintを作成する。ZIP作成・配布はCycle43のP4 OKまで禁止。

## Cycle 43: 様式2-6印刷倍率テスト期待値是正（Take2・P4 OK）

- **状態**: P2確定どおり、アプリ内原本の様式2-6を実測し倍率92%・印刷範囲`A1:AN53`を再確認（P2記載と一致）。`ExcelExportServiceTest.java`のJavadocコメントと`annualClosingBook_form24to26_printSettingsUnchangedByHotfix`の2-6アサーションのみを89%→92%へ是正。ファイル内の他の`89`該当箇所は無し。`app.version`をv1.09→v1.10へ更新。Docker pilotで変更前89%期待の既知失敗を再現後、変更後の単体テストと全件`mvn test`成功を確認済み。Take2では文書整合性だけを最小是正し、`git diff --check`の末尾空行指摘を解消。P4 OK。
- **P1設計書**: `docs/handoff/P1_Air_Blueprint/cycle_43_form26_print_scale_test_alignment.md`
- **P2指示書**: `docs/handoff/P2_Dex_to_CC/cycle_43_form26_print_scale_test_alignment.md`
- **P3報告(Take1)**: `docs/handoff/P3_CC_to_Dex/cycle_43_form26_print_scale_test_alignment.md`
- **P4差し戻し**: 製品変更・全件テストはOK。ただしcommit `a10f5c5`に対する`git diff --check`で`CURRENT_STATUS.md`末尾の余分な空行1件を検出し、P3報告の「無出力」と矛盾。共有作業ツリーを一時的に`git checkout`で上書きした手順も再発禁止とする。文書だけを最小是正し、Take2でP4再レビューする。詳細: `docs/handoff/P4_Rollback/cycle_43_form26_print_scale_test_alignment.md`。
- **P3報告(Take2)**: `docs/handoff/P3_CC_to_Dex/cycle_43_form26_print_scale_test_alignment_take2.md`
- **P4レビュー(Take2)**: `docs/handoff/P4_Dex_Review/cycle_43_form26_print_scale_test_alignment_take2.md`
- **次担当**: Kazumax。Cycle42の軽いExcel目視確認後に、ZIP作成・配布の最終判断を行う。

## Cycle 44: ワンクリックデータ引継ぎ更新バッチ（Take3・P4 OK）

- **状態**: 「データを引き継いで更新.bat」を新規実装し、`app.version`をv1.10→v1.11へ更新（Take1）。実装中に3件の環境固有の重大な落とし穴（①UTF-8保存だと日本語混在BATの構文解析が崩壊→CP932保存＋日本語文言の外部txt化、②LF改行のみだとcmd.exeの括弧ブロック解析が崩壊→CRLF統一、③`call`の相対ファイル名参照がこの実行経路で不安定→絶対パス化）を発見・是正。通常更新・停止済み旧版・バックアップ失敗・二重実行防止をフルE2Eで確認。**Take2**: P4差し戻しNG-1〜3に対応。(NG-1) `作業開始.bat`と同一のDocker Desktop自動起動・60秒待機ロジックを追加し、Docker Desktop完全停止状態からの自動復帰を実証。(NG-2) 新版起動失敗時に`docker compose down`（`-v`なし）で後始末し、旧版が再起動可能であることを実証（新版ビルド失敗を意図的に発生させ、旧版再起動→保存済み活動の表示まで確認）。(NG-3) フォルダー選択の検証をPowerShell側へ完全一本化し、CMD側は固定語彙の結果ファイルを`set /p`で読むだけにしてパイプ生展開を撤廃。`&`を含む特殊フォルダー名でも安全に動作することを分離ユニットテストで確認したが、**実際のWindows Explorer操作によるダイアログの人手インタラクションはCCの環境では実施不能**なため未実施（Kazumaxの実機確認を推奨）。全修正後、通常更新シナリオを再度フルE2Eで確認し成功。Docker pilotの既存全テストも無影響で成功。テスト中、実際の開発用コンテナには一切触れていない。
- **P1設計書**: `docs/handoff/P1_Air_Blueprint/cycle_44_one_click_update.md`
- **P2指示書**: `docs/handoff/P2_Dex_to_CC/cycle_44_one_click_update.md`
- **P3報告(Take1)**: `docs/handoff/P3_CC_to_Dex/cycle_44_one_click_update.md`
- **P4差し戻し**: `docs/handoff/P4_Rollback/cycle_44_one_click_update.md`（NG-1: Docker Desktop停止時に自動起動しない／NG-2: 新版起動失敗後にコンテナが残る／NG-3: ダイアログ未実証・特殊文字の安全でないCMD展開）
- **P3報告(Take2)**: `docs/handoff/P3_CC_to_Dex/cycle_44_one_click_update_take2.md`
- **P4差し戻し(Take2)**: `docs/handoff/P4_Rollback/cycle_44_one_click_update_take2.md`
- **状態**: NG-1/NG-2は是正されたが、FolderBrowserDialog経路は実操作未検証で、Windows PowerShell 5.1のUTF-8 BOMが`OK:<選択パス>`をBATで壊すおそれを検出。初心者にフォルダー選択をさせず、旧新版を同じ親フォルダーに置く「候補1件だけ自動更新」へ簡素化する。候補なし／複数ではDockerを起動せず変更ゼロで中断する。バックアップ同一秒衝突の確認も追加する。
- **P3報告(Take3)**: `docs/handoff/P3_CC_to_Dex/cycle_44_one_click_update_take3.md`
- **状態**: P2確定どおりフォルダー選択画面（`FolderBrowserDialog`・PowerShell経由の選択パス返却・結果ファイル）を完全撤廃し、新版の親フォルダー直下に有効な旧版候補がちょうど1件のときだけ自動更新する方式へ簡素化した。Docker Desktopの検出・自動起動は候補が1件に確定した後にのみ行うよう順序を変更（候補0件・2件以上では一切Dockerに触れない）。バックアップ確認条件はファイル名だけでなくサイズも比較するよう是正し、同一秒でのファイル名衝突でも新規/更新を正しく検出できることを分離ユニットテストで確認した。隔離環境で「候補0件」「候補2件以上」（いずれもDocker Desktopが起動されないこと・新版に`.env`/`backups`が作られないことを確認）、「候補1件・Docker Desktop完全停止状態からの横並び自動更新」（旧版のテスト活動データが新版v1.11の活動一覧に表示されることまでE2Eで確認）、「新版起動失敗後、旧版データが無傷で復旧できること」（Take2から無変更のコードを再確認、ただし`作業開始.bat`内部の`pause`をCCの非対話実行環境から自動突破できず、後始末ログそのものの再キャプチャは一部見送り）を実証した。クリーンZIP監査・`mvn -B test`全171件成功・`git diff --check`無出力も確認済み。利用者向け手順DOCXも2ステップ化（v1.02）。
- **P4レビュー(Take3)**: `docs/handoff/P4_Dex_Review/cycle_44_one_click_update_take3.md`
- **状態**: P4 OK。FolderBrowserDialogを撤廃し、旧新版を同じ親フォルダーに置いた候補1件だけを自動更新する方式へ安全化。候補0件／複数件はDocker・旧版・新版データに触れず停止する。Docker停止時の起動、バックアップ確認、旧活動の新版表示、失敗時の旧版復帰、クリーンZIPを確認済み。
- **P5報告**: `docs/handoff/P5_CC_to_Kazumax/cycle_44_v1_11_distribution_zip.md`
- **状態**: 監査済みコミット（`5eea6b3`/`ba391e6`）から`アイスホッケー書類ツール_v1.11_配布用.zip`（95ファイル・約344KB）をクリーン作成した。禁止物・秘密情報0件、必須ファイル全項目存在、`app.version=v1.11`を確認。展開はWindows Explorerの実際の展開エンジン（`Shell.Application`のCOM経由・shell32、右クリック「すべて展開」と同一処理）で行い、日本語ファイル名の文字化けなし・必須ファイル揃っていることを確認した。ZIPはプロジェクト直下に配置（旧版ZIPと同様Git管理外）。マウス操作によるExplorer実操作・Docker初回起動試験・DOCXのWord実開封はCC側では未実施（既知の制約、Kazumax確認を依頼）。
- **P4最終ZIP監査**: 手順書に「更新前に新フォルダーの作業開始を押さない」案内が欠け、先に起動すると更新BATが安全停止することを検出。BAT本体・秘密情報除外は合格。文書だけのTake4差し戻し: `docs/handoff/P4_Rollback/cycle_44_v1_11_distribution_zip.md`。
- **P3報告(Take4)**: `docs/handoff/P3_CC_to_Dex/cycle_44_v1_11_distribution_zip_take4.md`
- **状態**: NG-5対応。手順書DOCX（`_v1.03.docx`、`_v1.02.docx`は削除）の「新バージョンへの更新」節に、赤太字の警告段落（「作業開始.batを先に押さない、最初に押すのはデータを引き継いで更新.bat」）を追加し、手順を同じ順序で再構成した。見出しの誤字（引き継ぎで→引き継いで）も修正。今回このPCでMicrosoft Word（COM）が利用可能であることを確認できたため、従来のOOXML直接編集ではなくWord COM経由で編集し、PDF書き出し→Windows標準WinRT APIでのページ画像レンダリングにより実際の見た目を目視確認した（レイアウト崩れなし、警告が明確に表示されることを確認）。ZIPを再作成（95ファイル・約338KB）し、禁止物・秘密情報0件、必須ファイル全項目存在、`app.version=v1.11`、Explorer展開エンジンでの文字化けなしを再確認した。BAT・Java・DB・既存データは無変更。
- **P4レビュー(Take4)**: `docs/handoff/P4_Dex_Review/cycle_44_v1_11_distribution_zip_take4.md`
- **状態**: P4 OK。ZIPは345,839 bytes・95ファイルで、必須物は揃い、`.env`・バックアップ・開発物・旧手順書は0件。手順書のNG-5警告と番号順の更新手順を再確認済み。配布可。
- **次担当**: Kazumax。利用者へZIPを配布し、旧版と新版を同じ親フォルダーへ置くこと、新版では更新BATを最初に押すことを案内する。

## Obsidian知識運用試験: アイスホッケー後付け監査（保存済み）

- **Air候補**: `docs/handoff/P1_Air_to_Dex/obsidian_candidates.md`
- **Dex監査**: `docs/handoff/P2_Dex_Instructions/obsidian_candidates_audit.md`
- **保存済み**: `C:\Users\kazum\OneDrive\デスクトップ\Obsidian_Vault\MyVault\01_受信箱` に監査済み3件を保存。
- **ケーススタディ**: `C:\Users\kazum\OneDrive\デスクトップ\Obsidian_Vault\MyVault\03_プロジェクト総括\アイスホッケー書類ツール_プロジェクトケーススタディ.md`
- **運用改善**: 試運転ルールをv0.2へ更新。知識候補に加え、第三者へ説明できるケーススタディの作成・事実監査・保存承認の流れを追加。
- **状態**: 試運転の後付け保存を完了。次案件で候補提示とケーススタディ提案が自走するかを検証する。

## Cycle 45: 選手選択時の距離記憶・自動補完（Take8完了・Take8 P4レビュー待ち）

- **状態**: P2で、入力順に依存しない補完方針を承認した。初期表示の誤発火、保存済み/手入力済み値、通信中に利用者が変更した値を保護する条件を追加。DB/Java/Mapper/schema/Excelは変更対象外。
- **P1設計書**: `docs/handoff/P1_Air_Blueprint/cycle_45_route_distance_recall.md`
- **P2指示書**: `docs/handoff/P2_Dex_to_CC/cycle_45_route_distance_recall.md`
- **P3報告**: `docs/handoff/P3_CC_to_Dex/cycle_45_route_distance_recall.md`
- **状態**: `form.html`の距離補完JavaScriptを実装（旧`autoFetchDistance`を`tryAutoRecallDistance`へ一本化）。選手選択・交通手段の自家用車変更・会場変更の3トリガーのみで発火し、IIFE初期化・`syncAllDistanceLocks(false)`・`initRoutes()`では発火しない。行ごとの単調増加トークンで非同期競合を防止し、応答到着時にトークン・交通手段・出発地・到着地・距離欄空欄・交通費未編集を全て再確認する。出発地・到着地は利用者が直接編集するまで選手/会場の最新値に追従し続け、手入力した時点でその欄だけロックする設計（隔離検証中に会場変更時の追従漏れを発見し是正）。隔離環境（`compose.backup-verify.override.yaml`流用、`budget-cycle45-test`）で、入力順6パターン・未記憶区間・非自家用車・手入力保護・非同期競合（fetch遅延harness）・既存活動保護・複製時0リセットをすべて確認。Docker pilotで`mvn -B test`全171件成功。`app.version`をv1.11→v1.12へ更新。実際の開発用コンテナには一切触れていない。
- **P4判定**: NG。保存済み区間の上書き、非自家用車での出発地補完後退、スピナー操作と非同期応答の競合を同一修正束で是正する。詳細: `docs/handoff/P4_Rollback/cycle_45_route_distance_recall.md`。
- **P3報告(Take2)**: `docs/handoff/P3_CC_to_Dex/cycle_45_route_distance_recall_take2.md`
- **状態**: NG-1〜NG-3をまとめて是正。(NG-1) `initRoutes()`で保存済み区間を復元する際、非空ならdepManual/destManualを立てて保護し、選手・会場変更での上書きを防止。(NG-2) 出発地点の表示補完を`syncDepartureFromMember()`として独立させ、交通手段にかかわらず選手選択で動作するよう復旧（距離API・交通費計算は引き続き自家用車限定）。(NG-3) `spinDigit()`冒頭でその行の`bumpDistanceToken()`を呼ぶようにし、マウスのスピナー操作（input/changeイベントを発火しない）も明示操作として未完了の補完要求を無効化するようにした。NG-3は実際のマウスクリックで交通費スピナーを操作し、25秒遅延させたfetchの古い応答が手動設定値を上書きしないことを確認した。検証は既存の共用試験ボリュームを再利用・削除せず、Take2専用の新規隔離環境（`budget-cycle45-take2-*`）で実施し、使用後にその専用環境のみ削除した。Docker pilotで`mvn -B test`全171件成功。`app.version`はv1.12のまま据え置き（JS修正のみ）。
- **P4 Take2判定**: NG。明示した0円が後続補完で上書きされる点と、距離スピナーが他行の交通費まで再計算する点を是正する。`docs/handoff/P4_Rollback/cycle_45_route_distance_recall_take2.md`
- **P3報告(Take3)**: `docs/handoff/P3_CC_to_Dex/cycle_45_route_distance_recall_take3.md`
- **状態**: NG-4・NG-5をまとめて是正。(NG-4) 行ごとの`costManual`フラグを追加し、交通費欄への手入力・スピナー操作（値が0のままでも）・複製でない既存活動の読込時に立てて、以後`tryAutoRecallDistance()`が値に関わらず上書きしないようにした（複製時は既存の再計算フローを維持するため対象外）。(NG-5) `spinDigit()`の距離スピナー操作を、全行再計算の`recalculateTransportCosts()`から対象行のみの`calculateTransportCostForRow()`へ変更し、他の参加者の保存済み交通費を巻き込まないようにした（単価欄スピナーの全行再計算は既存仕様どおり維持）。実際のマウスクリックでの交通費0円設定・距離スピナー操作、6入力順序全件、行削除/選手変更中の遅延応答、既存活動保護、複製フローの非破壊を、Take3専用の新規隔離環境（`budget-cycle45-take3-*`、既存の共用ボリューム・Take2環境は未使用）で確認した。Docker pilotで`mvn -B test`全171件成功。`app.version`はv1.12のまま据え置き（JS修正のみ）。
- **P4 Take3判定**: NG。選手名入力中・未登録名や空欄確定時に古い選手の距離応答が残る競合を是正する。`docs/handoff/P4_Rollback/cycle_45_route_distance_recall_take3.md`
- **P3報告(Take4)**: `docs/handoff/P3_CC_to_Dex/cycle_45_route_distance_recall_take4.md`
- **状態**: NG-6を是正。`mirrorName()`（氏名欄の`oninput`、全キーストローク）で対応する支出行の`bumpDistanceToken()`を呼ぶようにし、1文字でも入力が変化した時点で以前の未完了要求を無効化するようにした。`autoFillDeparture()`も、未登録名・空欄への確定を含め、関数先頭で無条件にトークンを進めるよう変更した（従来は`!member`で早期returnしトークンを進めないまま抜けていた）。実際のテストで、A選手確定後にfetch応答前でB選手へ入力中・未登録名確定・空欄確定の3パターンすべてで、Aの古い応答が反映されないことを確認した。既存活動の初期表示での非発火、6入力順序全件、NG-4（明示0円保護）、NG-5（距離スピナー対象行限定）をTake4専用の新規隔離環境（`budget-cycle45-take4-*`、既存の共用ボリューム・他Take環境は未使用）で再確認した。Docker pilotで`mvn -B test`全171件成功。`app.version`はv1.12のまま据え置き（JS修正のみ）。
- **P4 Take4判定**: 保留。氏名入力時の要求無効化は改善したが、応答時の氏名・行対応照合と関連する競合検証が未達。`docs/handoff/P4_Rollback/cycle_45_route_distance_recall_take4.md`
- **P3報告(Take5)**: `docs/handoff/P3_CC_to_Dex/cycle_45_route_distance_recall_take5.md`
- **状態**: Take4の未達2件を是正。(1) `tryAutoRecallDistance()`の応答時再確認に、トークン・区間文字列照合とは独立した「氏名・行対応照合」を追加。要求時に名簿行の実体・氏名を記録し、応答時に支出行がDOMに接続中であること、対応する名簿行の実体・氏名が要求時と変わっていないことを確認してから値を反映する。(2) 検証中、A選手の自動補完完了後にB選手へ切替えると出発地だけが追従し、A由来の距離・交通費が取り残される別の欠陥を発見し是正した。行ごとの`distAuto`フラグ（自動補完由来であることを示す、手入力・スピナー操作で即解除）を追加し、出発地・到着地が実際に変化した時点で自動補完値のみを破棄・再取得する。保存済み・手入力値（`depManual`/`destManual`/`costManual`）は対象外。出発地点が偶然同一の選手2名を用いた隔離検証で、同一区間での切替（値維持）・異なる区間への切替（遅延応答を含め正しく再取得・旧応答discard）・B入力途中/未登録名/空欄確定を経た最終確定・行削除中の競合を確認し、実際に保存したDB値が表示値と一致することも確認した。NG-4・NG-5は実クリックで回帰確認済み。Docker pilotで`mvn -B test`全171件成功。`app.version`はv1.12のまま据え置き（JS修正のみ）。
- **P4 Take5判定**: NG。直接の区間編集後に旧距離・金額が残る問題と、補完値破棄後の合計表示不一致を是正する。`docs/handoff/P4_Rollback/cycle_45_route_distance_recall_take5.md`
- **P3報告(Take6)**: `docs/handoff/P3_CC_to_Dex/cycle_45_route_distance_recall_take6.md`
- **状態**: NG-7・NG-8を是正。(NG-7) `handleRouteFieldInput()`（区間テキスト欄の直接編集）に`invalidateAutoDistance(row)`を追加し、自動補完由来（`distAuto`）の古い距離・交通費が編集後の新しい区間と誤って組み合わさって保存されないようにした。手入力・保存値（`costManual`）は従来どおり保護され変化しない。(NG-8) `invalidateAutoDistance()`内で値クリア直後に`calculateTotals()`を同期的に呼ぶようにし、後続の検索が404・通信失敗で終了しても合計欄に古い金額が残らないようにした。検証中、既存活動（保存済み・保護対象）の区間を直接編集すると、区間表示だけが変わり保護された距離・交通費は変化しないため「存在しない組合せが警告なしに保存され得る」ことを確認した。これは保護設計の必然的な副作用であり、警告UIの新規追加はAir(P1)設計を要する機能拡張と判断し、本Take6では実装せず**Kazumaxへ判断を依頼**（区間直接編集後の自動再取得要否／保存時の不一致警告UIの要否）。6入力順序・NG-4〜6・既存活動保護・複製フローの回帰も確認。Docker pilotで`mvn -B test`全171件成功。`app.version`はv1.12のまま据え置き（JS修正のみ）。
- **Kazumax判断**: 区間直接編集後は記憶済み距離を再取得し、保存済み・手入力値がある区間変更は保存前に利用者へ確認する。両方Dex推奨案で確定。
- **P3報告(Take7)**: `docs/handoff/P3_CC_to_Dex/cycle_45_route_distance_recall_take7.md`
- **状態**: Kazumax確定仕様の2件を実装。(1) 区間直接編集後、自家用車・出発地/到着地が揃い保存済み/手入力値が無ければ記憶を再検索・補完する（編集していない側の欄は選手/会場で上書きしない）。(2) 保存済み・手入力済み（明示0円含む）の距離/交通費がある行で実際の区間が変わった場合、値を無断で書き換えず、保存時にSweetAlert2の確認ダイアログ（キーボード操作可能）で対象行を示して確認する。「戻って確認」は送信せず、「確認して保存」のみ送信する。離脱警告（beforeunload）の後退がないことも確認済み。隔離環境（`budget-cycle45-take7-*`）で新規6入力順序・自家用車以外・記憶なし404・複数行不一致・区間復元による再評価・既存活動のTake6相当シナリオの再確認・複製・NG-4/5実クリック回帰を確認。mvn test全171件成功。`app.version`はv1.12のまま据え置き（JS修正のみ）。
- **P4 Take7判定**: NG。片方の数値編集で保護確認が消える点、確認文言の断定、検索失敗時の案内不足を是正する。`docs/handoff/P4_Rollback/cycle_45_route_distance_recall_take7.md`
- **P3報告(Take8)**: `docs/handoff/P3_CC_to_Dex/cycle_45_route_distance_recall_take8.md`
- **状態**: NG-9〜11を是正。(1) NG-9: 距離・交通費の確認基準値（区間）を`distRouteBaseline`/`costRouteBaseline`に分離し、片方の編集・スピナー操作がもう片方の確認状態を無警告で解消しないようにした。距離の操作（手入力・スピナー）は既存仕様により交通費も機械的に再計算されるため、その場合のみ両基準値を揃えて更新する（判断根拠をP3報告に明記）。(2) NG-10: 確認ダイアログの文言から「一致していません」という断定を削除し、P2指示どおりの文言に統一。(3) NG-11: 距離欄に既定プレースホルダー「手入力してください」を設け、記憶なし(404)・通信失敗時は「記憶なし。手入力してください」に変化させ、ポップアップを重ねずに案内する。隔離環境（`budget-cycle45-take8-*`）で交通費だけ/距離だけ/両方変更・明示0円・元区間復帰・複数行・確認キャンセル/保存後DB値・遅延応答・既存活動・複製・NG-4/5実クリック回帰を確認。mvn test全171件成功。`app.version`はv1.12のまま据え置き（JS修正のみ）。
- **P4 Take8**: 機能差分レビューOK（独立E2E未実施、CC報告に基づく）。Kazumax確認用データでの実機確認は必須。利用者PCのDocker/DB起動障害は別件で未解決。`docs/handoff/P4_Dex_Review/cycle_45_route_distance_recall_take8.md`
- **P3報告(v1.12配布ZIP)**: `docs/handoff/P3_CC_to_Dex/cycle_45_v1_12_distribution_zip.md`
- **状態**: クリーン配布ZIP作成時の検証で、`データを引き継いで更新.bat`の`EXPECTED_VERSION`がCycle44作成時の`v1.11`のまま据え置かれ、`app.version=v1.12`の現パッケージでは更新バッチの自己検証が必ず失敗する不具合を発見し、`v1.12`へ是正（1行のみ、本件唯一のソース変更）。`59a518a`からクリーンZIP（`アイスホッケー書類ツール_v1.12_配布用.zip`、95ファイル・約345KB）を作成し、禁止物・秘密情報0件、必須ファイル全項目、`app.version=v1.12`、Explorer実展開エンジンでの文字化けなしを確認。リポジトリ外の隔離環境で、既存配布済みv1.11を旧版・新版v1.12を隣接配置し、`compose.yaml`のnetwork/volume名のみ専用隔離値へ置換（`validate_candidate`の文字列検証用に識別子はコメントで保持）した上で、旧版へ投入したテスト活動データが新版起動後も引き継がれ画面に表示されることを確認した。バッチ本体の対話実行（ダブルクリック相当）は自己検証・バージョン確認・バックアップ成立判定・旧版停止までの到達をログで確認したが、本セッションの自動化環境に対話可能なコンソール画面がないため、以降の`.env`引継ぎ・新版起動は同じ操作を直接実行して代替確認した（既知の制約）。隔離環境・Dockerイメージは検証後に完全削除し、実環境（`budget-system-app-1`/`budget-system-db-1`）は無停止・無変更。
- **P4 ZIP判定**: 保留。更新BAT本体の最後までの実行完了が未確認。`docs/handoff/P4_Rollback/cycle_45_v1_12_distribution_zip.md` の隔離検証が必要。
- **P3報告(ZIP Take2)**: `docs/handoff/P3_CC_to_Dex/cycle_45_v1_12_distribution_zip_take2.md`
- **状態**: Dex指示どおり、実際のマウス操作（`mcp__computer-use__*`）で配布ZIP実物をExplorerの実展開エンジンで展開し、「データを引き継いで更新.bat」を実際にダブルクリックして最後まで実行する隔離検証を行った。最初の実行で、Take1までは未発見だった実在の不具合（robocopy後のバックアップ引継ぎ判定で`%NEW_BACKUP_LATEST%`がcmd.exeの括弧ブロック解析時に空値へ凍結され、実際にはコピー成功していても`COPY_OK`が常に解除される）を実機再現で発見し、該当1行のみ遅延展開(`!VAR!`)へ修正（`git diff --stat`で1行変更のみを確認）。修正を反映して配布ZIPを再構築（95ファイル・353,574 bytes、SHA256 `7067e78a...` 、禁止物・秘密情報0件、必須ファイル全項目、`app.version=v1.12`、Explorer実展開エンジンで文字化けなし）し、このZIP実物を専用隔離環境へ展開して再度実際にダブルクリックで最初から最後まで実行、新版起動・識別用テストデータ（「Take2識別用検証活動99887766」）の引継ぎ表示・新版の停止/再起動後の表示保持を確認した。候補0件・候補2件以上の安全停止（Docker・ファイルに一切触れない）も実機で新規検証済み。バックアップ失敗・新版起動失敗の安全経路はCycle44 Take2で検証済みかつ本修正の影響を受けないコードのため未実施。隔離環境は完全削除し、実環境（`budget-system-app-1`/`budget-system-db-1`）は検証全体を通じ無停止・無変更。
- **P4 ZIP Take2判定**: ZIP・更新BAT差分レビューOK。CCによる実クリック通し試験の報告に基づく（DexはE2E再実行せず）。確認用データでのKazumax受入、および利用者PCの起動障害・既存データ確認が必要。`docs/handoff/P4_Dex_Review/cycle_45_v1_12_distribution_zip_take2.md`
- **次担当**: Kazumax。利用者側は旧版停止後の起動結果・データ表示を確認し、v1.12適用はその後に判断する。

## Current Cycle

- Cycle 45 (Route Distance Recall) - 機能・ZIP差分P4 OK。確認用環境での受入と利用者側起動障害の確認待ち
- Cycle 44 (One-Click Update) - Take4 P4 OK、v1.11配布ZIPを送付可能
- Release v1.10 Preflight - Dex横断監査OK。Kazumax最終実機確認とCCのクリーンZIP展開試験待ち
- Cycle 43 (Form2-6 Print Scale Test Alignment) - Take2 P4 OK。テスト全件成功、v1.10
- Cycle 42 (Template Identity Blanks) - P4 OK、軽いExcel確認待ち。全体テストの旧期待値不一致はCycle43で是正
- Cycle 41 (Strict Original Audit Fix) - Take2 P4 OK、軽いExcel確認待ち
- Cycle 40 (UI Physical Lock / Post-P4 Strict Original Audit) - 原本不一致2件はCycle41で是正済み
- Cycle 39 (Furusato Template Alignment) - P4 OK、軽いExcel確認待ち
- Cycle 38 (Official Template Migration) - Stage1/Stage2 Take2 P4 OK、軽いExcel確認待ち
- Cycle 37 (UI & Annual Validation) - P4 OK、配布ZIP再作成済み、Kazumax実機確認待ち
- Manual_Opt - 完了（共通テンプレート同期済み）

## 次の担当

- **Kazumax**: Cycle45 v1.12の確認用環境での受入と、利用者PCの起動障害・既存データ表示を確認する。
- **Kazumax**: `データを引き継いで更新.bat`の実機ダブルクリック実行（最終確認）。
- **Kazumax**: Cycle44 v1.11の配布を行う。更新利用者には、新版の「作業開始.bat」ではなく「データを引き継いで更新.bat」を最初に押すよう案内する。
- **Kazumax**: Cycle42の軽いExcel目視確認（5項目）後、ZIP作成・配布の最終判断を行う。

## 今回読むべきファイル

1. `AGENTS.md`
2. `docs/PROJECT_RULES.md`
3. 担当に応じた各種handoffファイル（Cycle44実装は `P2_Dex_to_CC/cycle_44_one_click_update.md`）

## Stop Conditions

- `mapper/*.xml` 等のDBスキーマ変更や保存ロジック変更は行わない。
- 復元時に `backup_before_restore_...` の自動取得が失敗した場合、**絶対に**復元処理へ進んではならない。（別Cycle）
- `docker compose` の `db` コンテナ以外に対してコマンドを発行してはならない（ホストDBへの接続禁止）。
- `git reset --hard` / `git restore .` / `git clean` の自動実行禁止
- ホストMySQLの認証情報を聞かない・入力しない・接続しない
- Git履歴書換え・force pushは別途明示承認なしに実行しない

## 履歴アーカイブ
- 古い進捗や過去サイクルの読み物一覧は `docs/handoff/STATUS_ARCHIVE.md` および各 handoff フォルダを参照
