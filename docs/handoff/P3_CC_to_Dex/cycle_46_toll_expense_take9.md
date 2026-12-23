# Cycle 46 有料道路代 Take9 P3報告（CC → Dex）

- 受領通番: 37（`[37: C46: Dex(P4) ⇒ CC(P3) Take9]`）
- 対象差し戻し: `docs/handoff/P4_Rollback/cycle_46_toll_expense_take8.md`（NG-35〜37）
- 親コミット: `662537d`（Take8、`[v1.19]`）
- `app.version`: v1.19 → **v1.20**

## 1. 今回の判定対象（実施した是正）

| 項目 | 内容 | 状態 |
|---|---|---|
| NG-35 | 印刷状態トグルが別画面の未確認更新を無条件採用し得る | **是正・検証済み** |
| NG-36 | DB既定値・既存値の契約照合が不足 | **是正・検証済み** |
| NG-37 | 残る受入（実HTTP等）と進め方 | **一部前進**（実HTTP基盤を導入。T1〜T6/T8全体は未完、下記参照） |

## 2. NG-35（印刷状態トグルの版照合）

### 2.1 Dexが指摘した具体的な競合順序

1. 画面Aが版0を表示。画面Bが先に活動本体を更新しcommit、版1に進む。Aのトグルは（版照合なしの`updatePrintedStatusAtomic`で）無条件に版2へ進め、Aはその版2を「自分が確認した内容」として単独/一括削除に使えてしまう。
2. トグルのトランザクション完了と、サーバーの再読込(`findById`)の間に誰かが更新しても、Aはその版を無確認で採用し得る。

### 2.2 是正内容

- `ProjectMapper.xml`に`updatePrintedWithVersionCheck`（`UPDATE ... WHERE id=? AND edit_version=?`）を新設。既存の`updatePrinted`（版照合なし）は、画面遷移を伴い毎回最新版を読み直す一括更新(`/activity/bulk/status`, `/export/bulk/status`)専用として残した（コメントで区別を明文化）。
- `ProjectService.updatePrintedStatusWithVersionCheck(projectId, isPrinted, editVersion)`を新設。`editVersion`がnull、またはDB側と不一致なら`ConcurrentEditConflictException`で安全停止し、印刷状態を一切変更しない。CASのUPDATE自体が版照合と版インクリメントを同一SQL文で原子的に行うため、「トグル完了とController再読込の間の競合」（指摘2.1-2点目）はそもそも発生し得ない。
- `ActivityController.togglePrintStatus`に`editVersion`パラメータを追加し、版不一致時はHTTP 409 + `{"error":"print_status_conflict"}`を返す（従来の無条件200は廃止）。
- `activity/list.html`: 印刷トグルボタンに`th:data-edit-version`を追加。JS側は送信時にこの値を使い、成功時のみ`applyEditVersionView`でチェックボックス・削除ボタン・トグルボタン自身のdata-edit-versionを同期する。409時は表示・保持版を一切変更せず、「他の操作によって既に更新されています。画面を再読み込みしてください」という専用メッセージを表示する（通信失敗と区別）。

### 2.3 検証

- `ProjectServiceNg35PrintStatusVersionCheckTest`（3ケース）: 正常系（現在版で成功・新版を返す）、null版拒否、**2つの独立した物理トランザクション**（`PlatformTransactionManager`+`PROPAGATION_REQUIRES_NEW`、`Cycle21SafetyAndTransactionTest`と同じ手法）でDexが指摘した具体的な順序（画面B先行commit→画面Aが見ないまま古い版でトグル）を再現し、409相当の例外で安全停止すること、画面Bの更新内容（活動名）が破壊されず残ることを確認。
- `ActivityControllerPrintStatusTest`（5ケース、既存3→5へ拡張）: MockMvcで正常系・不正ID・Service例外・**版不一致409**・**editVersion欠落時のnull伝搬と409**を確認。
- **`ActivityControllerNg35PrintStatusHttpIntegrationTest`（新規、2ケース）**: `@SpringBootTest(webEnvironment=RANDOM_PORT)` + 実HTTPクライアント(`TestRestTemplate`)で組み込みサーバーを実際に起動し、実際のController・Service・実DB（使い捨てテストDB）を経由して`/activity/print-status`を実際にPOSTし、(a) 版不一致時に実HTTPで409が返り印刷状態・画面Bの保存内容が変わらないこと、(b) 正常系で実HTTP経由の更新が実DBへ反映され新版が返ることを確認。これまでのTakeで繰り返し指摘された「実HTTP経由の検証がない」という指摘に対する、この機能束で初めての実HTTP統合テスト。

## 3. NG-36（DB既定値・既存値の契約照合）

### 3.1 Dexの指摘

Take7での「`ProjectMapper.insert`が常に0を明示するのでCOLUMN_DEFAULTは互換性に無関係」というCCの判断は、通常insert経路だけを根拠にしており、現契約（Dex(P2) cycle_46_concurrency_contract）が求める「`INT NOT NULL DEFAULT 0`・既存値非負を含む安全確認」の代わりにはならないと是正された。

### 3.2 是正内容

`schema.sql`の互換判定を次のとおり強化した。
- `COLUMN_TYPE='int'`かつ`IS_NULLABLE='NO'`かつ**`COLUMN_DEFAULT='0'`**（Take7で対象外としていたDEFAULTを契約どおり対象へ戻した）。
- **定義が期待どおりでも**、既存行の値に負数が混在していれば非互換として扱う（`SELECT COUNT(*) FROM projects WHERE edit_version < 0`）。この判定は、列が存在しない初回起動時にMySQLが未知列名をSQL準備段階でエラーにしてしまう問題を避けるため、動的SQL（PREPARE/EXECUTE）で列が存在する場合のみ実行するようにした。
- いずれの不一致も、既存の値・定義を一切変更せず、同じ列名への`ADD COLUMN`再実行による`Duplicate column name`エラーで安全停止する既存の仕組みをそのまま利用する。

### 3.3 検証

`ProjectServiceNg29EditVersionMigrationSafetyTest`へ、Dexが明示した以下のケースを追加（既存のDEFAULT非対象テストは契約どおり逆転させた）。
- 列なし→ADD（既存、成功）。
- 正しい列（`INT NOT NULL DEFAULT 0`）の無変更再起動（既存、成功）。
- `DEFAULT 99`（新規: 非互換・安全停止）。
- DEFAULT句なし（新規: 非互換・安全停止）。
- `NULL`許容（新規: 非互換・安全停止）。
- 符号なし(`UNSIGNED`)（既存Take7分、引き続き非互換・安全停止）。
- **定義は期待どおりだが既存値に負数(-1)が混在**（新規: 非互換・安全停止、既存値は変更されない）。

いずれも、非互換検出時に既存の値・定義が一切変更されていないことをあわせて確認した。

### 3.4 未実施

- 対応MySQLバージョン間のメタデータ表現・SQL mode差異の確認は、今回もMySQL 8.0単体での検証に留まる。
- 利用者に配布された旧版からの隔離DB移行、複数回起動、途中失敗後の再起動、旧/新バックアップ復元の実ドリルは、schema.sqlのこの1ブロック単体のテストに留まり、アプリ起動シーケンス全体を使った隔離環境での実施はまだ行っていない。

## 4. NG-37（残る受入と進め方）

### 4.1 今回実施した前進

- 上記NG-35の実HTTP統合テストにより、`@SpringBootTest(webEnvironment=RANDOM_PORT)` + `TestRestTemplate`という、この機能束で初めての実HTTP検証基盤を導入した（pom.xmlへ`spring-boot-restclient`・`spring-boot-resttestclient`を追加。Boot 4でTestRestTemplateが分離モジュール化されたための対応）。Dexが指示する「共通の識別用活動データを使う実HTTP保存→再読込→各出力」の土台として、次Take以降で再利用できる。

### 4.2 未実施（Dexの指示順(2)〜(4)に対応、正直に申告）

今回のTakeは分量上、NG-35/36とその回帰確認までで時間を使い切り、Dexが指示した(2)〜(4)の本体には着手できなかった。
- (2) 実HTTP保存→再読込→各出力・実Excel数式評価・2-7原本/印刷目視: 未実施。様式2-7のセル単位検証（Take8で実施済み）はあるが、2-2/2-2-1の数式再計算、2-3・2-4・2-6の実値評価は未実施。
- (3) 旧版からの隔離DB移行・複数回起動・途中失敗再開・旧/新バックアップ復元: 未実施（3.4節参照）。
- (4) 出力各入口でpreflightと生成の間に別トランザクションを挟むsnapshot試験: 未実施（NG-28から継続）。

T1〜T6/T8各項目をP2/既存受入表に対応付け、実行対象・手順・期待値・実測・証拠・未実施理由を記載する作業も未着手。推測で完了扱いにせず、次Takeへそのまま繰り越す。

## 5. 実行環境

- 使い捨てMySQL 8.0コンテナ（検証後削除済み）。本番コンテナ・本番DB・既存volumeには一切触れていない。
- `mvn test`最終結果: Tests run: 260, Failures: 0, Errors: 0（既存250件＋新規10件: NG-35用3件・ActivityControllerPrintStatusTest拡張分2件・実HTTP統合テスト2件・NG-36用3件）。

## 6. 次に必要な作業

1. Dexの指示順(2)〜(4)（実HTTP保存→各出力の実値確認、DB移行ドリル、snapshot試験）に本格着手する。今回導入した実HTTP基盤（`TestRestTemplate`）を再利用できる。
2. T1〜T6/T8の対応表整理（P2受入表との対応、実行対象・手順・期待値・実測・証拠・未実施理由）。
3. NG-36で未実施のSQL mode・MySQLバージョン差異・実バックアップ復元ドリルの実施可否・優先度の相談。

燃料0円・高速のみの扱いは、利用者回答まで現行の安全停止を維持（今回のTakeでは変更していない）。

## 7. ロールバック・復元保証範囲

- 本Takeの変更はコード（Java/HTML/XML）、pom.xml（テスト専用依存2件の追加）、schema.sqlの冪等DDL判定条件の改修のみ（既存カラムの削除なし）。本番DB・本番コンテナには一切触れていない。
- pom.xmlの追加依存（`spring-boot-restclient`, `spring-boot-resttestclient`）はSpring Boot BOM管理下のモジュールで、バージョンは親POM(4.0.6)に従う。本番ランタイムの挙動には影響しない（`spring-boot-resttestclient`はtestスコープ、`spring-boot-restclient`はRestTemplateBuilder提供のみで既存の自動構成を変更しない）。
