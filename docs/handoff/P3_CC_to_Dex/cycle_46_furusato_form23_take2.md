# Cycle46 ふるさと様式2-3安全停止 Take2（NG-40〜42是正）

- 受領: 通番66（`docs/handoff/P4_Rollback/cycle_46_furusato_form23.md`、対象`85b885e` v1.28、判定NG／配布不可）
- `app.version`: v1.28 → v1.29
- 通番64（復元方式の限定PoC・設計）の状況確認: 本Takeの作業開始前に`git status`で確認し、製品コード・DB変更は一切行われていないことを確認した（本Takeとは無関係のため着手・変更はしていない）。

## 対応方針の前提

Dexの判定（NG-40〜42）はいずれも「配布可否」ではなく「実証範囲・堅牢性の不足」の指摘であり、是正範囲を3点に限定した。既存の安全停止設計（preflight方式・専用例外・金額非含有エラー画面）自体の変更は行っていない。

## NG-40是正: Controller早期checkとService実呼出しの間の競合

**指摘**: `yearPreview`／`yearDownload`／`exportAnnual`は早期の`preflightForm23Compatibility`のみをcatchしており、その後の`buildAnnualPreview`／`exportAnnualClosingBook`自体（Service内部の最終防御）が投げる同例外を一切捕捉していなかった。早期検査通過後に別トランザクションでふるさと内示が追加されるような順序で、未捕捉のHTTP 500になり得た。

**是正内容**:
- `ExportController.yearPreview`: 早期preflight（重いビルドを避けるUX目的、そのまま維持）に加え、実際の`buildAnnualPreview`呼び出し自体も`try-catch(Form23UnsupportedSectionException)`で包み、モデル確定前（レスポンス未確定）に同じ安全な`redirect:...&error=form23_unsupported`へ変換するよう変更。
- `ExportController.yearDownload`: `response.setContentType`/`setHeader("Content-Disposition",...)`実行後、`exportAnnualClosingBook`呼び出し自体を`try-catch`で包み、例外時は`response.sendRedirect(...)`で安全な案内画面へ切り替え。ヘッダ設定済みでもServletレスポンスはボディ未書込の間は未コミットであり、ヘッダ上書き・redirectは安全であることを根拠とした。
- `ActivityController.exportAnnual`（legacy直URL）: 同様に`exportAnnualClosingBook`呼び出し自体を`try-catch`で包み、`activityRedirectUrl(...,"form23_unsupported")`へ`sendRedirect`。

対象ファイル: [ExportController.java](src/main/java/com/miyazaki/icehockey/budgetsystem/controller/ExportController.java), [ActivityController.java](src/main/java/com/miyazaki/icehockey/budgetsystem/controller/ActivityController.java)

## NG-41是正: 未設定・未知種別の金額漏れ

**指摘**: `aggregateDecidedCostsByTypeAndCategory`は`isKnownCategory()`の既知4区分（成年男子・成年女子・少年男子・少年女子）だけを様式2-3判定用の集計（`byTypeCategory`）に含めており、`targetCategory`が未設定・空・未知の活動の決算額は総額には反映されるのに様式2-3側の判定からは漏れ、`preflightForm23Compatibility`が誤って通過させる可能性があった。

**是正内容**:
- `isKnownCategory()`フィルタを撤廃し、未設定・空の場合は表示用ラベル`UNKNOWN_CATEGORY_LABEL = "(未設定)"`に正規化したうえで、既知4区分と同じ扱いで`byTypeCategory`のキーへ含めるよう変更。
- 2-2-1内訳欄（`writeTraining221Breakdown`）は既知4区分のラベルのみを`getOrDefault`で参照する設計のため、未知カテゴリの追加キーが混在しても通常出力の2-2-1欄には影響しない（無害に無視される）ことを確認済み。
- 呼び出し元を失った`isKnownCategory()`メソッド自体を削除。

対象ファイル: [ExcelExportService.java](src/main/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportService.java)

### 副作用として発覚・是正した既存テストの前提崩れ

既存`Cycle46Take14RemainingAcceptanceTest`の1テストが、意図的に`targetCategory`を未設定のままにして（「既知区分を設定するとwriteForm23Section()が一致行なしで例外停止するため」とコメントに明記）ふるさと決算額のAE17セル数式照合を行っていた。NG-41是正により未設定カテゴリも検出対象に入ったため、このテストは必ず安全停止するようになった。

これは原本`様式２－３`のふるさと欄（33行、`例）少年男子`の1行のみ）に非例示行が一切存在しないという物理的制約によるもので、カテゴリの指定有無によらず決算額が1円でもあれば安全停止するのが正しい挙動と判断し、テストを更新した（正しい記載方法自体はKazumax確認待ち、対象外は継続）。
- テストを安全停止の回帰確認（HTTP 200＋様式2-3案内表示）へ更新。
- AE17数式参照経路自体の確認は、決算額0円（安全停止対象外）の活動を使う新規テストへ分離した。

対象ファイル: [Cycle46Take14RemainingAcceptanceTest.java](src/test/java/com/miyazaki/icehockey/budgetsystem/controller/Cycle46Take14RemainingAcceptanceTest.java)

## NG-42是正: snapshot・競合の実測不足

**指摘**: `buildAnnualPreview`への`@Transactional(readOnly=true)`追加は前進だが、F4（2物理トランザクションでの各公開入口のsnapshot固定）の実測がなく、`mvn test`件数のみでF1〜F5すべてを実証したと読める記載だった。実ブラウザでの日本語案内・フィルタ保持・通常出力非後退の確認も求められていた。

**是正内容（自動テスト）**:
新規`Cycle46Furusato23ConcurrencyTest.java`を、既存`ExcelExportServiceNg28SnapshotIsolationTest`と同じ`PlatformTransactionManager`直接操作パターンで作成し、以下2点をNG-40とは分けて実証した。
1. `publicEntryPoints_reflectLatestCommittedState_notStalePreflightSnapshot`: Controller相当の早期`preflightForm23Compatibility`が通過した**後**に、別の`REQUIRES_NEW`トランザクションでふるさと内示額をコミットし、その後`buildAnnualPreview`／`exportAnnualClosingBook`それぞれの直接呼び出しが`Form23UnsupportedSectionException`を正しく投げることを確認（＝NG-40の是正が、Controller-Service間の競合に対して十分であることの根拠）。
2. `repeatableRead_withinSingleOpenTransaction_formAllocationLookupStaysConsistent`: `budgetAllocationMapper.findOne`に対するREPEATABLE READのsnapshot固定自体（単一の開いたトランザクション内での連続読み取りが、その間の他トランザクションのコミットを反映しないこと）を実証。

対象ファイル: [Cycle46Furusato23ConcurrencyTest.java](src/test/java/com/miyazaki/icehockey/budgetsystem/service/Cycle46Furusato23ConcurrencyTest.java)

**是正内容（実ブラウザ検証、NG-42が明示要求した証拠）**:
本番の`budget-system-app-1`／`budget-system-db-1`・volume`budget-pilot-db-data`には一切接続・変更していない。使い捨て隔離MySQLコンテナ2つ（検証後すべて`docker rm -f`で削除済み、現在は本番2コンテナのみ稼働）にそれぞれ接続する専用アプリインスタンス（`spring-boot:run`、ポート18099/18098、検証後プロセス停止済み）を起動し、built-inブラウザで実際に操作した。
- 未設定カテゴリ（NG-41の直接対象）・全年度まとめて出力（`scope=all_year`）: 「様式2-3（変更実績報告書）に書き込める正式な種別行がないデータがあるため、年度末出力を中止しました。」という日本語案内と、対象区分・種別（(未設定)）・決算額有無のリストが正しく表示されることを確認。
- 既知カテゴリ（成年男子、従来のNG-39再現条件）・絞り込み出力（`budgetTypeId=3&targetCategory=成年男子`）: 同様に安全停止し、リダイレクト先URLに`budgetTypeId=3&targetCategory=成年男子&...`がそのまま保持されていること（絞り込み条件の保持）を確認。どちらの場合もURLおよび画面に活動名・金額は一切含まれないことを確認。
- 通常出力の非後退: 正常データ（区分1、成年男子、決算額3,000円）の活動一覧からの「まとめて（2-4〜2-6）」出力がプレビュー画面まで正常に到達し、実際のExcelダウンロードが成功することを確認。同条件のふるさと活動（区分3、decided cost 5,000円、単独出力時は2-3を含まない）単独の「まとめて（2-4〜2-6）」出力も正常にプレビューまで到達することを確認（単独出力は年度末出力と異なり2-3を含まないため、どちらも様式2-3の安全停止の影響を受けない）。

## 検証

- 使い捨て隔離コンテナ（`cc-ng4042-mysql`、合成データのみ、検証後削除済み）で`mvn test`を実行し、**281件成功、Failures 0、Errors 0**を確認（既存278件 + 新規Concurrencyテスト2件 + AE17数式分離テスト1件、Take14の1件は内容更新）。
- `.\mvnw.cmd -q -DskipTests compile`実行、`target/classes/application.properties`の`app.version=v1.29`同期を確認。
- 実ブラウザ検証はすべて上記の使い捨て隔離環境のみで実施。検証完了後、隔離コンテナ2つ・専用アプリインスタンス2つ・一時SQLファイルはすべて削除・停止済みであることを確認した。`docker ps`で本番`budget-system-app-1`／`budget-system-db-1`が検証開始前と変わらず稼働中であること、`docker volume ls`で`budget-pilot-db-data`以外の新規volumeが残っていないことを確認した。

## 対象外・未実施（継続）

- 復元(NG-38)・提出ルール自体の確定（利用者確認待ち）は引き続き対象外。
- `mvn test`件数はNG-40〜42の是正内容の網羅性を示すものであり、F1〜F5の帳票全体の受入試験そのものを代替するものではない（Dexの指摘どおり、記載上もこの区別を明記した）。
- NG-40是正の「ControllerとServiceの間」の競合そのものを、実HTTPリクエスト1本の中でのタイミング依存レースとして自動テスト化することはしていない（Service層での直接呼び出しによる検証に留めている）。これは意図的にタイミング依存のflakyテストを避けたためであり、必要であればDexの判断で追加要求してほしい。
