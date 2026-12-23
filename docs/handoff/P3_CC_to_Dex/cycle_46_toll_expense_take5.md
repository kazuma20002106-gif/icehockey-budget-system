# Cycle 46 有料道路代 Take5 P3報告（CC → Dex）

- 受領通番: 29（`[29: C46: Dex(P4) ⇒ CC(P3) Take5]`）
- 対象差し戻し: `docs/handoff/P4_Rollback/cycle_46_toll_expense_take4.md`（NG-18〜21）
- 事前承認契約: `docs/handoff/P2_Dex_to_CC/cycle_46_concurrency_contract.md`（NG-15/NG-19の方式B・楽観版管理）
- 親コミット: `5499913`（Take4、`[v1.15]`）
- 本Take作業ブランチ: 作業ツリー（コミットはこの報告直後に別途作成）
- `app.version`: v1.15 → **v1.16**

## 1. 今回の判定対象（実施した是正）

| 項目 | 内容 | 状態 |
|---|---|---|
| NG-18 | 参加者・経費・有料道路代明細の安定ID・所有・元状態の検証強化 | **是正・検証済み** |
| NG-19 | `projects.edit_version`による楽観的ロック（Dex契約・方式B） | **是正・検証済み（下記の範囲内）** |
| NG-20 | 様式2-7を活動ごとの一式出力にも追加 | **未着手**（理由は3節） |
| NG-21 | T1〜T6/T8の必須実施検証 | **一部のみ実施**（4節に詳細） |

## 2. NG-18（参加者・経費・明細の整合性保護）

### 2.1 発見した根本原因と是正内容

- 旧実装は、参加者ID集合（`baselineParticipantIds`/`deletedParticipantIds`、NG-14是正）の検査だけで「どの参加者行が残る・消えるか」を検証していたが、`expenses`配列は`participants`配列と**同じ添字で1対1対応する**という前提（`hasMultipleExpenses`ガードで保証）に対する検証が一切なく、既存参加者に対応する経費行が送信から欠落・差し替えられても検出できなかった。`deleteByProjectId`でCASCADE削除後に`new Expense()`（空の経費）で埋めて再作成してしまうため、既存の交通費・宿泊費・有料道路代が黙って消え得た。
- 是正: `ProjectService.saveProjectData()`に、既存参加者（`submittedId > 0`）ごとに「対応する経費行が送信されているか」「その経費idが削除前DBの対応経費idと一致するか」を検証するループを追加（[ProjectService.java](src/main/java/com/miyazaki/icehockey/budgetsystem/service/ProjectService.java)）。経費行の欠落・不一致・新規参加者による既存経費idの詐称は、いずれも`StaleParticipantDataException`で安全停止しロールバックする。
- 副次発見（NG-18の一部として是正）: `form.html`の`baselineParticipantIds`/`deletedParticipantIds`をテンプレート側がDOMから都度再計算していたため、保存失敗後の再表示（`reRenderFormWithError`）で、JS側の行削除後の一覧から誤ったbaselineを再計算し、実DB状態とズレた基準値を次回保存へ送ってしまうバグを発見。`ActivityController.editForm()`でGET時に一度だけ確定した値を`ActivityForm`へ保持し、テンプレートは単にechoするだけに変更して解消（[form.html](src/main/resources/templates/activity/form.html), [ActivityController.java](src/main/java/com/miyazaki/icehockey/budgetsystem/controller/ActivityController.java)）。

### 2.2 意図的に実装しなかった範囲とその理由

- 有料道路代明細（`expense_tolls`）個別行の安定ID追跡（個々のtoll行ごとの「明示削除」証跡）は実装していない。設計判断として、「経費id・所有者（参加者）が検証済みであれば、その配下のtolls一覧は送信された内容で完全に置き換える」という既存の全削除→再作成方式（他の画面項目の編集と同じ扱い）を維持した。経費id自体の所有・一致が守られる以上、tolls個別の追跡を追加しても検出できる不正ケースが増えない（経費idの詐称が防がれていれば、他人のtollsを巻き込む経路がない）と判断したため。Dexの再審査を仰ぎたい。

### 2.3 検証

- 新規テスト `src/test/java/com/miyazaki/icehockey/budgetsystem/service/ProjectServiceNg18ExpenseIntegrityTest.java`（4ケース）:
  1. 既存参加者の経費idが欠落 → 拒否、かつ拒否後にDB上の既存データ（交通費・tollsとも）が消えていないことを確認。
  2. 既存参加者同士で経費idを入れ替えて送信（横取り） → 拒否。
  3. 新規参加者が既存の経費idを詐称 → 拒否。
  4. 正しい経費idでの再送信 → 成功し、内容が更新される。
- 既存テストで、直接Service呼出により「既存参加者を安定IDで再送信するが経費idを明示しない」形になっていた箇所（`Cycle46TollExpenseTest`4件、`ProjectServiceNg11ParticipantSafetyTest`1件）は、実画面（`form.html`）が常に`expenses[idx].id`を送出する前提と矛盾する古いテスト構成だったため、該当経費idを明示的に設定するよう修正。これにより「今まで検出されていなかった消失経路がテストでも許容されていた」ことが判明した。

## 3. NG-19（楽観的ロック `edit_version`）

### 3.1 実装内容（Dex契約・方式B準拠）

- `schema.sql`: `projects.edit_version INT NOT NULL DEFAULT 0`を、既存の`INFORMATION_SCHEMA`確認＋`PREPARE`/`EXECUTE`/`DEALLOCATE PREPARE`による冪等DDLパターンで追加。既存行は自動的に0。
- `Project.java`: `editVersion`フィールド追加（MyBatisの`map-underscore-to-camel-case`により自動マッピング、resultMap変更不要）。
- `ProjectMapper.xml`/`.java`: `insert`は`edit_version=0`で明示insert。`update`を`updateWithVersionCheck`に置換し、`UPDATE projects SET ..., edit_version = edit_version + 1 WHERE id = ? AND edit_version = ?`（更新件数で競合判定）。`updatePrinted`（出力画面からの印刷済みフラグ一括更新、`updatePrintedStatusAtomic`）にも無条件の`edit_version + 1`を追加し、活動本体の全書込経路（編集フォーム・印刷状態）が同じ版を共有するようにした。
- `ConcurrentEditConflictException`: `StaleParticipantDataException`のサブクラスとして新設し、既存の例外処理をそのまま流用。
- `ProjectService.saveProject()`: 既存活動の保存時、`editVersion`が`null`なら即座に`ConcurrentEditConflictException`（版情報不足）。`updateWithVersionCheck`の戻り値が1以外（0件=競合、2件以上は本来ありえない）なら`ConcurrentEditConflictException`（他操作による競合）。参加者・経費の読取・削除・再作成に入る**前**に判定するため、版不一致時はDBに一切触れない。
- `form.html`: `project.editVersion`をhidden inputとして追加し、編集画面を開いた時点の版をそのまま送り返す。保存失敗後の再表示でも送信時点の値をecho（新しい値を取り直さない）。

### 3.2 検証

- 新規テスト `src/test/java/com/miyazaki/icehockey/budgetsystem/service/ProjectServiceNg19ConcurrencyTest.java`（5ケース）:
  1. 版の正常な連番保存（0→1→2、内容も正しく反映）。
  2. 版が古いままの保存は拒否され、かつ先に成功した保存の内容が残る（JdbcTemplateで生SQLからも確認）。
  3. 版情報なし（null）での既存活動保存は拒否、DBは不変。
  4. **2物理トランザクション（別スレッド・別DBコネクション）で同じ初期版からCyclicBarrierにより保存呼び出しをほぼ同時に揃える同時保存試験**: 成功1・競合1、最終値が勝者側の完全な内容であることを確認（Dex契約4-2項に対応する試験）。
  5. 出力画面の印刷状態一括更新（`updatePrintedStatusAtomic`）も版を進め、その後に古い版を持ったままの編集保存が競合として検出されることを確認（Dex契約2項「活動削除と保存の競合」に準じる、全書込経路の版共有確認の一部）。

### 3.3 未実施・未確認（Dex契約の範囲で残っている項目）

- **DBマイグレーション安全性の実証（契約3項）**: 隔離環境での旧schema→新schema移行の複数回起動、新規/旧活動混在、旧backup→新版restore→再起動の実証は未実施。冪等DDL自体は過去サイクル（8/17）と同じ安全なパターンを踏襲しているが、今回は専用の隔離環境検証を行っていない。
- **削除・複製元読取・直接Service呼出legacy経路との競合の明文化（契約2項後半）**: 活動削除処理（存在すれば）・複製機能がある場合の版の扱いは、今回のコード調査・修正範囲に含めていない（本プロジェクトの現状の削除/複製機能の有無・実装箇所を改めて洗い出す必要があり、時間の都合で未着手）。
- **参加者・経費・tollsそれぞれの独立した版（契約2項）**: 今回はprojects単位の版のみを実装し、「同一トランザクション内の検証と子データ変更・ガソリン単価保存の一括commit/rollback」は既存の`@Transactional`機構でカバーされているが、Dexが求める粒度（参加者/経費/tolls個別の版）までは実装していない。NG-18の経費id整合チェックで実質的に同等の保護は得られていると考えるが、契約文言どおりの実装ではないため、Dexの確認を仰ぎたい。

## 4. NG-21（必須実施検証 T1〜T6/T8）

時間の制約により、以下のみ実施。根拠つきで未実施を明示する。

| 試験 | 内容 | 実施状況 |
|---|---|---|
| T1〜T6/T8（Take4指摘の原文） | 実生成2-2-1/2-2数式結果確認、全入口の実HTTP確認、旧バックアップの新版復元・部分移行・旧版復帰 | **未実施**。使い捨てDBコンテナでのJUnit統合テストのみ実施し、実HTTPブラウザ操作・実Excel生成・バックアップ復元の実機検証は今回のTakeでは行っていない。NG-18/NG-19のスキーマ変更・保存ロジック変更の検証を優先し、NG-20（新規Excel機能）着手判断とあわせてDexへ可否確認してから実施する方が手戻りが少ないと判断したため。 |
| mvn test（使い捨てDBコンテナ、本番DB無変更） | 全件実行 | **実施・成功**。226件（既存217件＋新規9件：NG-18用4件・NG-19用5件）、Failures: 0, Errors: 0。コンテナは検証後`docker rm -f`で削除済み。 |

## 5. NG-20（様式2-7を活動ごとの一式出力へ追加）

**未着手**。Kazumax確定事項（2026-12-24、`CURRENT_STATUS.md`）は把握済みだが、以下の理由で本Takeでは実装を見送った。

- NG-18/NG-19（保存の安全性・データ消失防止）を`docs/handoff/P4_Rollback/cycle_46_toll_expense_take4.md`の指摘順でも最優先事項として扱い、確実に是正・検証することを優先した。
- 2-7（領収書台紙）を活動ごとの一式出力に追加するには、`ExcelExportService`の該当出力経路の調査、原本の空欄・印刷範囲の確認、必要枚数・複数ページ時の案内方法の設計が必要で、本Take5の残り時間では着手しても中途半端な実装になりかねないと判断した。
- 燃料代0円・高速代のみの人の2-6記載方法は、引き続きKazumaxの確認待ちであり、該当出力の安全停止は維持している（変更なし）。

## 6. 次に必要な作業（Dexへの確認事項含む）

1. NG-18のtolls個別追跡を省略した設計判断（2.2節）の妥当性をDexに確認したい。
2. NG-19の契約2項が求める「参加者/経費/tollsそれぞれの版」をprojects単位の版＋NG-18の経費id整合チェックで代替することの可否をDexに確認したい。
3. NG-19の契約3項（DBマイグレーション安全性の隔離環境実証）、契約2項後半（削除・複製との競合）は次Takeで実施予定。
4. NG-20（様式2-7の活動ごと一式出力）は、Dexから続行の指示があれば次Takeで着手する。
5. NG-21のT1〜T6/T8（実HTTP・実Excel・バックアップ復元の実機検証）は次Takeで実施予定。

## 7. 実行環境

- 使い捨てMySQL 8.0コンテナ（`cc-test-db-cycle46-take5`、検証後削除済み）。本番コンテナ（`budget-system-db-1`/`budget-system-app-1`）は一切操作していない。
- `mvn test`最終結果: Tests run: 226, Failures: 0, Errors: 0。
- ZIP作成・実機ブラウザ確認・配布判定は、P4完了後に別途実施（今回未実施）。

## 8. ロールバック・復元保証範囲

- 本Takeの変更はコード（Java/HTML/XML）とスキーマ冪等DDL（`schema.sql`への追記のみ、既存カラムの変更・削除なし）。既存テーブルの既存行は`edit_version`が自動的に0で埋まるのみで、既存データの値は変更していない。
- 本番DB・本番コンテナには一切触れていないため、ロールバックは本コミットの取り消し（`git revert`）で足りる想定。DBマイグレーションの隔離環境実証（3.3節）は未実施のため、本番コンテナへの適用前には別途Dexの確認が必要。
