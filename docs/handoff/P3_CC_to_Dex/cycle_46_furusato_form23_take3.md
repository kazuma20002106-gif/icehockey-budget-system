# Cycle46 ふるさと様式2-3安全停止 Take3（NG-43〜45是正）

- 受領: 通番68（`docs/handoff/P4_Rollback/cycle_46_furusato_form23_take2.md`、対象`f52a8aa` v1.29、判定NG／配布不可）
- `app.version`: v1.29 → v1.30
- 通番64（復元方式の限定PoC・設計）の状況確認: 本Take開始前に`git status`で製品コード・DB変更が一切ないこと、`docker ps`/`docker volume ls`で本番`budget-system-app-1`/`-db-1`・`budget-pilot-db-data`のみが稼働中であることを確認した（本Takeとは無関係のため着手・変更はしていない）。

## NG-43是正: 未知種別の部分一致による誤分類

**指摘**: `findCategoryRow`の部分一致フォールバック（`normalized.contains(target)`）は、検索対象（未知種別含む）がシート上のどの行ラベルにも部分文字列として一致すれば書き込み先行を確定してしまい、例えば未知種別「男子」が既知の正式行「成年男子」へ誤って部分一致し、未知種別を既存の正式行へ自動で寄せてしまう経路が存在した。

**是正内容**:
- 既知4区分の定数`KNOWN_TARGET_CATEGORIES = Set.of("成年男子", "成年女子", "少年男子", "少年女子")`を新設。
- `findCategoryRow`に`allowContainsFallback = KNOWN_TARGET_CATEGORIES.contains(category)`を導入し、**検索対象(category)自体が既知4区分のいずれかである場合のみ**部分一致フォールバックを許可するよう変更。未知種別（null・空・未設定・表記違いの入力ミス等）は常に完全一致のみを試み、一致しなければ安全に`-1`（未対応）を返す。
- 既知区分向けの「ふりがな等の表記ゆれ救済」という元の設計意図自体は維持。

対象ファイル: [ExcelExportService.java](src/main/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportService.java)

**検証（`Cycle46Furusato23Take3Test.java`、実際のService呼び出し）**:
- `ng43_unknownCategory_partialSubstringOfKnownCategory_isNotSilentlyMappedToKnownRow`: 未知種別「男子」（「成年男子」の部分文字列）が`preflightForm23Compatibility`で安全に検出され、検出項目の種別名が「男子」のまま（「成年男子」等へ書き換えられていない）ことを確認。
- `ng43_unknownCategory_withDecoration_stillNotMatched_evenThoughKnownCategoryDecorationWould`: 前後に空白を付与した未知種別「　男子　」も同様に停止することを確認（既知区分なら救済される装飾パターンでも、未知種別は救済対象にならないことの確認）。
- `ng43_unsetOrBlankCategory_safelyStops_notMatchedToAnyKnownRow`: `targetCategory`未設定（null）の活動が「(未設定)」として安全停止することを確認（NG-41との整合性回帰確認）。
- `ng43_knownCategories_stillResolveCorrectly_regressionCheck`: 既知4区分のうち2区分（成年男子・成年女子）を決算額・内示額それぞれで組み合わせても、通常どおり例外なく解決できることを確認（既知区分への限定フォールバックが正常系を壊していないことの回帰確認）。

## NG-44是正: レスポンス・URLへの業務値混入

**指摘**: ダウンロード2経路（`yearDownload`/`exportAnnual`）は`Content-Disposition`/xlsx Content-Type設定後に`sendRedirect`するが、これらのヘッダが確実に取り消される実HTTP証拠がなかった。また共用ヘルパー`setupRedirectUrl`/`activityRedirectUrl`が`targetCategory`・`projectName`・団体名・代表者名をURLへ載せており、「業務値をURLへ載せない」という設計意図と両立していなかった。

**是正内容**:
- 既存の`setupRedirectUrl`/`activityRedirectUrl`（non_official_name・toll_unconfirmed等、他の多数のエラーコードが共用する既存helper）は**一切変更していない**。form23_unsupported専用の最小URLビルダー`form23UnsupportedRedirectUrl`（`ExportController`）/`form23UnsupportedActivityRedirectUrl`（`ActivityController`）を新設し、year・budgetTypeId・month・scope・固定エラーコードのみを含み、業務値は一切含めないようにした。
- 業務値（targetCategory・projectName・団体名・代表者名）はSpring標準のFlashMap機構（`RequestContextUtils.getOutputFlashMap`）へ保持する方式へ変更。
  - `yearPreview`（戻り値が`"redirect:..."`の通常ハンドラ）では`RedirectAttributes.addFlashAttribute`相当の通常経路で問題なく保存される。
  - `yearDownload`/`exportAnnual`（`response.sendRedirect()`を直接呼ぶvoidハンドラ）では、**DispatcherServletがFlashMapを自動保存するのはSpringの`RedirectView`描画を経由した場合のみであり、手動`sendRedirect()`では自動保存されない**ことを実装中に発見した。このため、`FlashMapManager.saveOutputFlashMap(flashMap, request, response)`を明示的に呼び出す方式へ修正し、セッションCookie発行を含む標準のSessionFlashMapManager機構へ正しく乗せた（詳細は「発覚した問題と対応」参照）。
  - GET側（`ExportController#yearSetup`・`ActivityController#list`）では、リクエストパラメータがnullの場合のみflash由来のModel値へフォールバックする`resolveFlashString`/`resolveFlashInteger`ヘルパーを新設し、表示用model属性とDB再検索用ローカル変数の両方を解決する。
- ダウンロード2経路の遅延例外catch（Service内部最終防御で検出された場合）には`response.reset()`を追加し、xlsx用に設定済みの`Content-Type`/`Content-Disposition`を確実に取り消してから安全なredirectへ変換する。

対象ファイル: [ExportController.java](src/main/java/com/miyazaki/icehockey/budgetsystem/controller/ExportController.java), [ActivityController.java](src/main/java/com/miyazaki/icehockey/budgetsystem/controller/ActivityController.java)

### 発覚した問題と対応: 手動sendRedirect()ではFlashMapが自動保存されない

実装直後の実HTTPテストで、ダウンロード経路のレスポンスにセッションCookie（`Set-Cookie`）が一切発行されないことを発見した。調査の結果、SpringのFlashMap永続化（`FlashMapManager.saveOutputFlashMap()`の呼び出し）は`RedirectView.renderMergedOutputModel()`からのみ行われ、ハンドラがvoidで直接`HttpServletResponse.sendRedirect()`を呼ぶ経路ではこの呼び出し自体が発生しないため、`RequestContextUtils.getOutputFlashMap(request)`へ積んだ値は保存先を失い消えることが判明した。両Controllerの`putForm23FlashAttributes`ヘルパーに`RequestContextUtils.getFlashMapManager(request)`を取得して明示的に`saveOutputFlashMap(flashMap, request, response)`を呼ぶ処理を追加し、通常の`"redirect:..."`戻り値と同じ機構（セッションCookie発行含む）に正しく乗るよう修正した。修正前後で実HTTPテストにより発見・検証している（下記「検証」参照）。

**検証（`Cycle46Furusato23Take3Test.java`、実HTTP・実302レスポンス・実302リダイレクト先への実GET追跡）**:
- `ng44_redirectUrl_containsNoBusinessData_andFilterIsPreservedViaFlash_forFilteredPreview`: `/export/year/download`へ既知カテゴリ（成年男子）・区分3（ふるさと、原本に非例示行が無いため必ず安全停止）で実POSTし、302レスポンスの`Location`ヘッダに種別名・活動名・金額・団体名・代表者名が一切含まれないこと、固定エラーコード（`form23_unsupported`）と業務値ではない絞り込み条件（`budgetTypeId=3`）のみが残ることを確認。発行された`Set-Cookie`をそのままGETへ引き継ぎ、遷移先画面に様式2-3の安全停止案内が表示され、種別の絞り込みドロップダウンにflash経由で復元された選択状態（`value="成年男子" selected="selected"`）が反映されること（入力保持）を確認。
- `ng44_lateException_afterHeadersSet_responseIsResetBeforeRedirect_realHttpRaceViaTestHook`: NG-45是正と同じテスト専用同期フック方式（後述）で、新設した`NG_40_TEST_HOOK`（`buildAnnualClosingWorkbook`冒頭、Service内部最終防御群の直前）を使い、Controller早期preflight通過**後**・Service内部最終防御実行**前**というタイミングを実HTTPリクエスト経由でsleepなしに決定的に作り出し、その間に別物理トランザクションで競合する内示額をコミットした。結果、302レスポンスの`Content-Disposition`ヘッダが残っていないこと、`Content-Type`にxlsxのMIMEタイプ（spreadsheetml）が残っていないこと、レスポンスボディに部分的なxlsxバイト列が残っていないこと、`Location`に業務値が含まれないことを実際のHTTPレスポンスで確認した。

## NG-45是正: snapshotのサービス経路実測未達

**指摘**: Take2の`Cycle46Furusato23ConcurrencyTest`はService呼出し前に別コミットしたケースとmapper直接利用のsnapshot確認に留まり、公開`buildAnnualPreview`/`exportAnnualClosingBook`内部で検査後・生成前に別物理トランザクションがコミットした場合の実proxy・snapshot・生成結果そのものは未実証だった。

**是正内容**:
- `ExcelExportService`に`public static Runnable NG_45_TEST_HOOK = () -> { };`を新設し、`buildAnnualClosingWorkbook`内の`preflightForm23Compatibility(year, projectIds);`直後・`populateForm23`が内示額を再読取する直前にのみ呼ばれるようにした。本番コードパスでは常にデフォルトのno-opのまま変更しない。
- 同一目的の第2フック`NG_40_TEST_HOOK`（`buildAnnualClosingWorkbook`冒頭、Service内部の最終防御preflight群を呼ぶ直前）も新設し、NG-44の実HTTP検証（Controller早期checkとService内部最終防御の間のタイミング）にも流用した。
- どちらもpublicにしたのは、`service`パッケージ（`Cycle46Furusato23ConcurrencyTest`）と`controller`パッケージ（`Cycle46Furusato23Take3Test`）の両方のテストから差し替える必要があるためで、この可変性自体を製品機能として使わない。

対象ファイル: [ExcelExportService.java](src/main/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportService.java)

**検証（`Cycle46Furusato23ConcurrencyTest.java`、CountDownLatch+ExecutorServiceによる実スレッド並行実行、sleep不使用）**:
- `buildAnnualPreview_usesSameSnapshotForPreflightAndGeneration_evenWhenConcurrentCommitHappensBetween`: `buildAnnualPreview`をバックグラウンドスレッドで実行し、`NG_45_TEST_HOOK`到達を待ってから別物理トランザクションで内示額を10000→88888へ変更・コミットし、フックを解放。結果の`Form23Row.getAllocated()`が10000のまま（88888を反映しない）ことを確認し、公開入口自身の内部でsnapshotが検査時点のまま一貫していることを実証した。
- `exportAnnualClosingBook_usesSameSnapshotForPreflightAndGeneration_evenWhenConcurrentCommitHappensBetween`: 同様のパターンで`exportAnnualClosingBook`を実行し、生成されたxlsxバイト列をPOIでパースして様式２－３シートのK列（内示額）セル値が20000のまま（77777を反映しない）ことを確認した。

## 検証

- 使い捨て隔離コンテナ（`cc-ng4345-mysql`、ホストポート32771、合成データのみ、検証後`docker rm -f`で削除済み）に接続して`mvn test`を実行し、**全289件成功、Failures 0、Errors 0**を確認（既存281件 + NG-43/NG-44検証6件 + NG-45検証2件）。
- `.\mvnw.cmd -q -DskipTests compile`実行、`target/classes/application.properties`の`app.version=v1.30`同期を確認。
- 検証完了後、隔離コンテナを削除し、`docker ps`で本番`budget-system-app-1`/`budget-system-db-1`のみが稼働中であること、`docker volume ls`で検証前と変わらないことを確認した。本番DB・volume・backupsへの接続・読み取りは本Take中一切行っていない。

## 対象外・未実施（継続）

- 復元(NG-38)・提出ルール自体の確定（利用者確認待ち）は引き続き対象外。
- targetCategory未設定ケースを安全停止させる改修（NG-41）に伴う、ふるさとAE17試験の正式な記載方法の確定は、引き続きKazumax確認待ち（Take2から継続）。
- 通番64（復元方式の限定PoC・設計）は今回も製品コード・DB変更なしのまま維持。本Take3とは独立した別依頼として、再開可否はKazumax/Dexの指示待ち。
