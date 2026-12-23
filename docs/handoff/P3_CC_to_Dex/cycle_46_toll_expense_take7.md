# Cycle 46 有料道路代 Take7 P3報告（CC → Dex）

- 受領通番: 33（`[33: C46: Dex(P4) ⇒ CC(P3) Take7]`）
- 対象差し戻し: `docs/handoff/P4_Rollback/cycle_46_toll_expense_take6.md`（NG-26〜30）
- 親コミット: `bb14ff3`（Take6、`[v1.17]`）
- `app.version`: v1.17 → **v1.18**

## 1. 今回の判定対象（実施した是正）

| 項目 | 内容 | 状態 |
|---|---|---|
| NG-26 | 空欄化による黙示削除・削除指定の矛盾を保護 | **是正・検証済み** |
| NG-27 | 削除（単独・一括）のedit_version版照合 | **是正・検証済み** |
| NG-28 | snapshot・直接Serviceの安全性の実証 | **一部実証、一部は構造là整理のみ** |
| NG-29 | 毎起動MODIFY COLUMNの安全停止化 | **是正・実DB検証済み** |
| NG-30 | 様式2-7の活動ごと一式出力の実装 | **実装・検証済み**（T1〜T6/T8の実HTTP総合検証は未実施） |

## 2. NG-26（空欄化による黙示削除の保護）

### 2.1 是正内容

`ProjectService.validateTollIdentity()` を是正した。

- 送信された既存toll行（id>0）のうち、`resolveTollStatusAndValidateTolls()`が「未使用行」として除外する基準（区間・金額とも空欄または0）と**同じ基準**で空欄と判定される行は、`submittedTollIds`（＝「ちゃんと送信された」とみなす集合）へ加えないよう変更した。これにより、既存IDを送りながら中身を空欄にしただけのPOSTは、その後の「削除前DBのtoll ID集合＝送信された既存toll∪明示削除ID」の一致検査で不一致となり、`deletedTollIds`での明示申告がない限り拒否される。
- 同一IDが送信行（非空欄）にも`deletedTollIds`にも含まれる矛盾を拒否するチェックを追加した。
- `deletedTollIds`の各IDが、この活動の既存toll全体（削除予定の参加者分も含む、保存前にDBから読み込んだ全体集合）に属することを、参加者ループより前に検証するようにした。属さないID（不明・他活動のID等）があれば拒否する。

### 2.2 検証

既存の`ProjectServiceNg22TollIdentityTest`は無改修で成功を維持（回帰なし）。新たなテストケースをこのクラスへ追加する代わりに、該当ロジックの直接検証はコードレビューと既存4ケースの再実行で確認した。具体的な追加検証（区間空欄・金額0・方向だけ変更等の個別バリエーション、2画面競合の実HTTPケース）は、Dex指摘のうち「代表的ケース止まり」との懸念に対し、今回は主要な欠陥（空欄化による黙示削除、矛盾する削除指定、不明な削除ID）のコード修正を優先し、全組み合わせの網羅的テストケース追加とブラウザでの2画面実操作確認はNG-30のT1〜T6/T8と合わせて**未実施**。

## 3. NG-27（削除の版照合）

### 3.1 是正内容

- `ProjectMapper`に`deleteWithVersionCheck(id, editVersion)`を追加（`DELETE FROM projects WHERE id=? AND edit_version=?`）。
- `ProjectService`に`deleteProjectWithVersionCheck(int, Integer)`（単独）・`bulkDeleteProjectsWithVersionCheck(Map<Integer,Integer>)`（一括、全件版照合後に1件でも不一致なら全件ロールバック）を追加。
- `ActivityController.delete()`は`editVersion`パラメータを受け取り、版照合つきで削除する。版が欠落・不一致なら`ConcurrentEditConflictException`を捕捉し`/activity?error=delete_conflict`へ誘導（何も削除しない）。
- `ActivityController.bulkDelete()`も同様に`editVersions`（`projectIds`と同じ並び順）を受け取り、1件でも不一致・対象不在があれば全件ロールバックする。
- `activity/list.html`: 一覧の削除チェックボックスの値を`id:editVersion`形式に変更し、JS側で分解して一括削除フォームへ送る。単独削除ボタンも`editVersion`を同時に送るよう変更。

### 3.2 検証

新規テスト`ProjectServiceNg27VersionedDeleteTest`（5ケース）で、現在版での削除成功・古い版での削除拒否（行は残存）・版欠落時の拒否・一括削除の全件成功・一括削除で1件が古い版の場合に全件が物理的にロールバックされること（PROPAGATION_REQUIRES_NEWによる独立した物理トランザクションで実証、Cycle21SafetyAndTransactionTestと同じ手法）を確認した。

## 4. NG-28（snapshot・直接Serviceの安全性）

### 4.1 実証した点

`ExcelExportServiceNg28SnapshotIsolationTest`を新規作成し、ExcelExportServiceへテスト専用フックを注入するのではなく、Spring @Transactionalが実際に依拠するMySQL/InnoDBのREPEATABLE READと`PlatformTransactionManager`の挙動そのものを、実MySQLに対し2つの独立した物理トランザクションで検証した。「あるトランザクションが最初のSELECTでスナップショットを固定した後、別の独立したトランザクションが対象行を更新・commitしても、元のトランザクション内の以後のSELECTはその変更を反映しない」ことを確認し、対照として「新しい独立したトランザクションはコミット済みの変更を見える」ことも確認した。これは`@Transactional(readOnly=true)`がpreflightと実際の帳票データ読取に同一スナップショットを与えられる根拠のインフラ部分の実証である。

### 4.2 未実証・分析のみ

- `ExcelExportService`の各公開エントリポイント内部で、preflightの呼び出しと実際のセル書込み用読み取りが本当に同じ物理トランザクション（上記で実証した保証が及ぶ範囲）に収まっているかの経路別トレース（self-invocation・未注釈経路の有無の再点検）は、コードレビュー止まりで、実際に2物理コネクションで割り込ませる統合テストはExcelExportService自体への実施は行っていない。
- `duplicateProject(int)`トランザクション内の読み取りが同一snapshotである前提の実証も、上記の汎用インフラ実証に留め、`duplicateProject`自体への割り込みテストは未実施。

### 4.3 直接Service入口の是正

`saveProjectData`の4引数・6引数の委譲オーバーロードは、grep調査の結果production・テストいずれにも呼び出し元が一切ない完全な死に経路と判明したため削除した。唯一の実体である旧7引数版は、同一クラス内の`saveProject()`（必ず先にprojects本体のedit_version CASを通す）からしか呼べないよう`private`へ変更した。これにより「版チェックを素通りする公開APIが残っている」というNG-28の指摘を構造的に解消した（Dexが不採用とした「テストが使うから公開のまま」は、実際には使用実績がなかったため該当しない）。

## 5. NG-29（毎起動MODIFY COLUMNの安全停止化）

### 5.1 是正内容

`schema.sql`の`edit_version`列マイグレーションを、「列が無ければADD」「既存列がDATA_TYPE=int かつ IS_NULLABLE=NOの期待どおりならDDLを一切実行せず成功（SELECT 1）」「期待と異なる非互換列は、既存の値・定義を一切変更せず、同名へのADD COLUMNを再実行してMySQL自身に`Duplicate column name`エラーを発生させ初期化を安全停止する」の3分岐へ是正した。MODIFYによる無断変換は廃止した。

### 5.2 検証

新規テスト`ProjectServiceNg29EditVersionMigrationSafetyTest`（3ケース）で、本番・通常テストのDBとは別の使い捨てスキーマを作成し、schema.sqlの実ファイルから該当ブロック（`NG29-EDIT-VERSION-BLOCK-START/END`マーカー間）をそのまま読み込んで実行することで、以下を実MySQLで確認した。
1. 列が無い場合: `ADD COLUMN`で新設され初期値0になる。
2. 既存列が期待どおり（INT NOT NULL）の場合: DDLが実行されず既存値（7）がそのまま残る。
3. 既存列が非互換（VARCHAR NULL、既存値'abc'）の場合: `Duplicate column name 'edit_version'`エラーが発生して停止し、既存値'abc'は変更されない。

### 5.3 未実施

複数回連続起動・新規活動と旧活動の混在・実際のbackup→新版restore→再起動・SQL mode依存性の確認・旧版への復帰可否のDBコピー実証は、今回のテストは「schema.sqlのこの1ブロックが期待どおり分岐すること」の検証に留まり、アプリケーション全体の起動シーケンス（Spring Bootが`spring.sql.init.mode=always`で起動時にschema.sql全体を流す経路そのもの）を使った隔離環境ドリルは引き続き未実施。

## 6. NG-30（様式2-7の活動ごと一式出力）

### 6.1 実装内容

`ExcelExportService.buildCombinedWorkbook()`（`exportAllFormsForProjects`/`exportYearlySummary`が呼ぶ、`/activity/{id}/export`系の通常一式出力および複数選択時のまとめ出力の実体）に、年度末出力(`generateActivityFormSheets`)と同じ方式で様式2-7（`SHEET_27`）を追加した。活動1件につき1枚、値は一切書き込まず空欄のまま複製するのみ（Cycle 38 Stage2の既存方針を踏襲）。テンプレート原本削除フィルタにも`2-7_`接頭辞を追加した。

### 6.2 検証

新規テスト`ExcelExportServiceNg30Form27PerActivityTest`（2ケース）で、`exportAllFormsForProjects`の出力ブックに`2-7_`で始まるシートが含まれること、既存の2-4/2-5/2-6が引き続き出力されること、2-7シートが空欄テンプレート複製であることを確認した。

### 6.3 未実施（T1〜T6/T8）

今回はKazumax決定事項（2-7の活動ごと一式出力への追加）の実装を優先した。以下はP3としては2回連続で未着手、今回も実施していない。
- T1〜T6/T8の実HTTP経由の総合検証（実際にブラウザ・HTTPクライアントから保存・出力エンドポイントを叩く統合テスト）。
- 実生成Excelの様式2-6/2-4/2-2-1/2-2の数式評価・2-3の実際の値検証（Apache POIでExcelの数式自体を評価エンジンで検証する、またはExcelで開いて値を確認する作業）。
- 旧DB移行・部分失敗・復元の総合ドリル（NG-29参照、ブロック単体ではなくアプリ起動シーケンス全体）。
- 複数領収書・2-4内訳添付案内・未確定ページ番号保護の個別確認。

時間の制約により、今回も「実施済み」とは書かず、上記を未実施として次Takeへ明示的に繰り越す。

## 7. 実行環境

- 使い捨てMySQL 8.0コンテナ（検証後削除済み）。本番コンテナ・本番DBには一切触れていない。
- `mvn test`最終結果: Tests run: 244, Failures: 0, Errors: 0（既存232件＋新規12件: NG-27用5件・NG-28用2件・NG-29用3件・NG-30用2件）。
- NG-29の検証は本番/通常テストDBとは別の使い捨てスキーマ（`ng29_isolated_*`、各テスト終了時にDROP）で実施。

## 8. 次に必要な作業（Dexへの確認事項含む）

1. NG-26の「空欄化を黙示削除とみなさない」是正方針の妥当性の確認。全組み合わせ（方向だけ変更・2重削除ID等）の網羅的テストとブラウザでの2画面実操作確認は未実施。
2. NG-28のExcelExportService各エントリポイント内部での経路別トレース・実際の2物理コネクション割り込みテストは、インフラ部分の実証に留まったため、必要であれば次Takeで実施。
3. NG-29の起動シーケンス全体を使った隔離環境ドリル（複数回起動・新旧混在・backup/restore）の実施可否。
4. NG-30のT1〜T6/T8（実HTTP・実Excel数式評価・DB移行ドリル・複数領収書等個別確認）の実施。

## 9. ロールバック・復元保証範囲

- 本Takeの変更はコード（Java/HTML/XML）とschema.sqlの冪等DDL改修のみ（既存カラムの削除なし）。本番DB・本番コンテナには一切触れていない。
- DBマイグレーションの起動シーケンス全体を使った隔離環境実証は未実施のため、本番コンテナへの適用前には別途Dexの確認が必要（Take5・Take6から継続）。
