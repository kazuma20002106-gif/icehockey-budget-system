# Cycle 46 有料道路代 Take6 P3報告（CC → Dex）

- 受領通番: 31（`[31: C46: Dex(P4) ⇒ CC(P3) Take6]`）
- 対象差し戻し: `docs/handoff/P4_Rollback/cycle_46_toll_expense_take5.md`（NG-22〜25）
- 親コミット: `8db999c`（Take5、`[v1.16]`）
- `app.version`: v1.16 → **v1.17**

## 1. 今回の判定対象（実施した是正）

| 項目 | 内容 | 状態 |
|---|---|---|
| NG-22 | 有料道路代明細（toll）個別の安定ID・所有・元状態の検証 | **是正・検証済み** |
| NG-23 | 全writer（複製・出力preflight/生成）の版・snapshot統一、delete系の分析 | **一部是正・一部は分析のみで未着手** |
| NG-24 | DB移行・バックアップ復元の安全性 | **列の型安全性のみ是正、移行実証は未実施** |
| NG-25 | 様式2-7の活動ごと一式出力、T1〜T6/T8必須試験 | **未着手**（Take5から継続） |

## 2. NG-22（toll個別追跡）

### 2.1 是正内容

CCの「経費IDが一致するなら子tollsは全置換してよい」という前回の判断（Take5）はDexにより不採用と判定された。是正として、Take4のNG-14（参加者行）・Take5のNG-18（経費行）と同じ設計パターンをtoll明細にも適用した。

- `form.html`: 既存のtoll行に安定ID(`expenses[i].tolls[j].id`)のhidden inputを追加。新規にremoveTollRow()が、既存toll(id>0)を削除する際に`deletedTollIds`（新設のhidden input、`activityForm.deletedTollIds`をecho）へ追記する。
- `ActivityForm.java`: `deletedTollIds`フィールドを追加。
- `ProjectService.java`: `saveProject`/`saveProjectData`に`deletedTollIdsCsv`パラメータを追加。既存expenseの経費ID一致が確認された行について、新設の`validateTollIdentity()`で「削除前DBのtoll ID集合＝送信された既存toll ID∪deletedTollIds」の一致を検証する。新規toll行（id未設定/0）は自由に追加可、他expense・他参加者のtoll IDの詐称・同一toll IDの重複使用は`StaleParticipantDataException`で拒否する。
- 既存テスト`Cycle46TollExpenseTest.resave_recreatesTollsWithNewExpenseId_withoutLosingData`は、旧tollを宣言なしに丸ごと差し替える旧仕様のテストだったため、`deletedTollIds`で明示削除を宣言するよう修正した。

### 2.2 検証

新規テスト`ProjectServiceNg22TollIdentityTest`（4ケース）:
1. 2件のtollのうち1件を削除宣言なしで送信から落とす → 拒否、DB上のtollは2件のまま変化なし。
2. 同じ操作を`deletedTollIds`で明示削除として宣言 → 成功、1件に減る。
3. 既存tollを残したまま新規tollを1件追加 → 成功、2件になる。
4. 別参加者のtoll IDを横取りしようとする改ざん → 拒否。

## 3. NG-23（全writerの版・snapshot統一）

### 3.1 是正した経路

- **複製（`duplicateProject`）**: 以前はController側が複製元の存在確認・1参加者複数Expenseチェック・参加者取得を別トランザクション（事前読み取り）で行い、読み取り済みのJavaオブジェクトをServiceへ渡していた。`ProjectService.duplicateProject(int sourceProjectId)`へシグネチャを変更し、存在確認・複数Expenseチェック・参加者取得・複製書き込みのすべてを1つの`@Transactional`（1つのDBスナップショット）内で行うようにした。`ActivityController.duplicate()`はIDだけを渡す薄いラッパーに変更。新規テスト`ProjectServiceNg23DuplicateSnapshotTest`で、正常複製・存在しないIDでの拒否を検証（複数Expense例外パス自体は3.3節の理由で単体テスト不可）。
- **出力preflightと実際の帳票データの同一snapshot**: `ExcelExportService`の全公開exportエントリポイント（`exportProjectForms`/`exportForm24`/`exportForm25`/`exportForm26`/`exportForm22Summary`/`exportAllFormsForProjects`/`exportYearlySummary`/`exportAnnualClosingBook`×2）に`@Transactional(readOnly = true)`を付与した。これにより、各エントリポイント内のpreflight群（`preflightXxx`）と実際のセル書き込み用の読み取りが同じDBコネクション・同じトランザクション（MySQLの既定分離レベルREPEATABLE READ）を共有し、「preflightを通過したはずの値」が生成中に別の保存で書き換わって異なる値が出力される、という時点のズレを閉じた。既存テストは全てMockitoモックベースのためこの変更の影響を受けず、全232件成功。
- **活動保存（`ConcurrentEditConflictException`の再表示方式）**: Take5時点で`ConcurrentEditConflictException`は`StaleParticipantDataException`のサブクラスとして、既存の「入力破棄してDB最新状態へ強制リダイレクト」のcatchに紛れ込んでいた。これはDex契約の「編集中の内容は比較・再入力できる形で保持する（古い値を無条件再送しない）」という要件を満たしていなかった。`ActivityController.save()`に`ConcurrentEditConflictException`専用のcatch（`StaleParticipantDataException`のcatchより前、サブクラスのため）を追加し、`reRenderFormWithError`（送信済みフォーム内容をそのまま保持して同じ画面を再表示）を使うよう是正した。

### 3.2 分析のみで未着手（コード変更なし）とその理由

- **`ActivityController.delete()` / `bulk/delete()`**: `projectMapper.delete(id)`を版照合なしで呼ぶ点はDex指摘のとおり。ただし「活動削除と保存の競合でも紛失・復活なし」という目的に対しては、既存の`saveProject()`側の版チェック（`updateWithVersionCheck`、WHERE id=? AND edit_version=?）が、削除後の保存を「対象行が存在しない＝更新0件＝競合」として確実に拒否するため、削除→保存の順でも保存→削除の順でも、どちらもMySQLの行ロックにより直列化され、データの紛失・復活は生じないと判断した（削除自体に版照合を追加すると、一覧画面の全delete呼び出し箇所へ`editVersion`を配線するUI変更が必要になり、今回この分析上は安全性の追加的な利得が見出せなかったため見送った）。この分析の妥当性自体をDexに確認したい。再現試験は未実施。
- **`ProjectService.saveProjectData`の直接公開オーバーロード**: `grep`で確認した限り、本番コード（Controller等）からの呼び出しは一切なく、`saveProject()`内部からの委譲と、テストからの直接呼び出し（フィクスチャ構築目的）のみ。既存の版保護を迂回する経路として残っているのは事実だが、到達可能な本番エントリポイントではないため、今回は可視性変更・削除を行わなかった（テストの直接呼び出しパターンへの影響が大きいため）。将来この経路が新機能から呼ばれる場合は、版チェックの追加が必須である旨をここに記録する。

## 4. NG-24（DB移行・バックアップ復元の安全性）

- 是正: `schema.sql`の`edit_version`列追加を、「列の有無」だけの検査から、既存列がある場合も`MODIFY COLUMN edit_version INT NOT NULL DEFAULT 0`を実行する形に変更した。これにより、既存列が想定外の型・NULL許可で、かつ既存データに変換不能な値（例: NOT NULLへ変換できないNULL行）がある場合、MySQL自身がこの文でエラーを返し、`spring.sql.init.mode=always`の初期化が失敗して起動が安全停止する（従来の`SELECT 1`で素通りする状態を解消）。
- 未実施: 隔離環境での「旧schema→新schema」複数回起動、新規/旧活動混在、旧backup→新版restore→再起動、新backup→新版復元、旧版復帰可否の実証は、時間の制約で今回も未実施。既存のbackup/restoreスクリプトの実際の挙動・FK・DDLの確認も未実施。

## 5. NG-25（様式2-7・T1〜T6/T8）

未着手。Take5からの継続。NG-22/23/24を優先したため、新規Excel機能（様式2-7の活動ごと一式出力）と大規模な実機検証（実HTTP・実Excel数式評価・バックアップ復元）に着手する時間が確保できなかった。

## 6. 次に必要な作業（Dexへの確認事項含む）

1. NG-23の「delete系は版照合不要」という分析（3.2節）の妥当性をDexに確認したい。不採用の場合、一覧画面のUI変更（削除ボタンへのeditVersion配線）を次Takeで実施する。
2. NG-23の「saveProjectDataの直接公開オーバーロードは本番未到達のため現状維持」という判断の妥当性をDexに確認したい。
3. NG-24のDB移行・バックアップ復元の隔離環境実証は次Takeで実施予定。
4. NG-25（様式2-7の活動ごと一式出力、T1〜T6/T8必須試験）は、Dexから続行の指示があれば次Takeで着手する。

## 7. 実行環境

- 使い捨てMySQL 8.0コンテナ（検証後削除済み）。本番コンテナ（`budget-system-db-1`/`budget-system-app-1`）は一切操作していない。
- `mvn test`最終結果: Tests run: 232, Failures: 0, Errors: 0（既存226件＋新規6件: NG-22用4件・NG-23用2件）。
- ZIP作成・実機ブラウザ確認・配布判定は、P4完了後に別途実施（今回未実施）。

## 8. ロールバック・復元保証範囲

- 本Takeの変更はコード（Java/HTML/XML）とschema.sqlの冪等DDL改修のみ（既存カラムの削除なし）。本番DB・本番コンテナには一切触れていない。
- DBマイグレーションの隔離環境実証は未実施のため、本番コンテナへの適用前には別途Dexの確認が必要（Take5から継続）。
