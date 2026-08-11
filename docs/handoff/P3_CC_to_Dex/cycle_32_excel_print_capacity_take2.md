# Cycle 32 Take2: Excel 印刷設定・収容上限 — P4差し戻し対応報告

[C1: CC(P3) ⇒ Dex(P4) Take2]

`docs/handoff/P4_Rollback/cycle_32_excel_print_capacity.md` の指示どおり、NG-1・NG-2のみを最小範囲で対応した。原本xlsx・DB・Mapper・保存処理・本体実装コード（`ExcelExportService.java`等）には**一切変更を加えていない**。今回の対応は`ExcelExportServiceCycle32Test.java`のテスト強化のみで完結した。

## 調査結果の要約（なぜ本体コード修正が不要だったか）

P4がNG-1で指摘した「実出力の2-4 drawingにanchorが0件」という現象を調査した結果、**Cycle 32で新規に発生したバグではなく、既存の`pruneTemplateEllipses24Side`（Cycle 32では無変更）が仕様通りに動作した結果**であることが判明した。

- POIの`workbook.cloneSheet()`は実際にはdrawing（図形）を正しく複製している。診断で `original sheet anchors = 12` → `cloneSheet()`後も `cloned sheet anchors = 12`、原本自体も複製後12個のまま変化なしを確認した。
- 様式2-4テンプレート原本のdrawing1.xmlには楕円anchorが合計**12個**存在し、内訳は以下のとおり（CCクルーAが独立に`drawing1.xml`を直接パースし同一の結果を得て確認済み）。
  - 印刷範囲外（AL〜AN列=col37-39、Excel11〜18行=row10-17）: **正確に8個**（本Cycleで削除対象とする「未使用の飾り楕円」）
  - 印刷範囲内の選択丸（既存`pruneTemplateEllipses24Side`が管轄、col4-17／21-34）: **左右あわせて4個のみ**。内訳は`PROJECT:遠征試合`（左右各1個）・`CATEGORY:成年男子`（左右各1個）の2種類だけで、`CATEGORY:成年女子`・`少年男子`・`少年女子`・`PROJECT:強化練習`に対応する丸は、**そもそも原本テンプレートに存在しない**。
- P4がDocker pilotで実際に確認した活動は`targetCategory=成年女子`だった。この区分に対応する選択丸は原本に元々ないため、既存ロジックが「一致なし＝削除」と正しく判定した結果としてanchorが0件になった。これは原本テンプレートの図形が一部区分分しか用意されていないという、Cycle 32以前からの制約であり、`pruneStrayEllipses24`（Cycle 32新設）の誤動作ではない。

この結論を、実在するラベル（`CATEGORY:成年男子`）を使った新規テストで直接証明した。

## NG-1: 「8個だけ削除」の受入テストが仕様を満たしていない — 対応内容

### 修正1: ベースライン数の厳密化

`exportForm24_strayEllipsesOutsidePrintAreaAreRemoved`を`exportForm24_strayEllipsesOutsidePrintAreaAreRemoved_exactlyEight`へ改名し、`assertTrue(count > 0 && count <= 8)`（範囲チェック）から`assertEquals(8, baselineStrayCount)`（厳密一致）へ強化した。

### 修正2: keep対象が消えないことの直接証明（新規テスト）

新規`exportForm24_keepMatchingSelectionCircle_survivesStrayPruning`を追加。`targetCategory="成年男子"`（原本に実在する唯一のCATEGORY丸）のProjectで単独出力し、以下を検証する。

- LEFT側keep範囲（col4-17）: 選択丸が**1個残る**
- RIGHT側keep範囲（col21-34）: 対象プロジェクトのない側のため**0個**
- stray範囲（col37-39,row10-17）: **0個**（8個すべて削除済み）

### 受入確認（P4指示4項目）

| 受入確認項目 | 結果 |
|---|---|
| 1. 原本の対象外側楕円数を`assertEquals(8, ...)`にする | 対応済み |
| 2. keepを返す組合せのProjectを使い、出力後にその対象内の楕円が少なくとも1個残ることを検査する | 対応済み（`成年男子`で1個残存を確認） |
| 3. 実際のDocker年度末出力について、外側楕円0件に加えkeepケースの単票出力で内側選択丸が残ることを確認する | CCクルーAが原本drawing1.xmlの直接パースで同一結果を独立検証。Docker実出力についてはP4での再検証も予定されている（下記「未確認事項」参照） |
| 4. keepケースで残らない場合は原因を特定して最小修正する。全図形復元・削除範囲拡大・原本編集は禁止 | 今回のkeepケース（成年男子）では正しく1個残ることを確認済みのため、コード修正は不要だった |

## NG-2: service防御の「出力ゼロバイト」テストがない — 対応内容

`ExcelExportServiceCycle32Test.java`に以下4件を新規追加した。いずれも`ExcelCapacityExceededException`の送出と、`ByteArrayOutputStream.size()==0`（出力streamへ1バイトも書き込まれていないこと）の両方を同一テスト内で検証する。

| テスト | 経路 | 超過条件 | 期待コード |
|---|---|---|---|
| `exportForm25_29participants_throwsAndWritesNothing` | `exportForm25` | 29名 | `form25_capacity` |
| `exportForm26_11costParticipants_throwsAndWritesNothing` | `exportForm26` | 交通費・宿泊費0円、個人雑費のみで11名（雑費のみの参加者を11名として数えることも同時検証） | `form26_capacity` |
| `exportAllFormsForProjects_capacityExceeded_writesNothing` | `exportAllFormsForProjects`（`buildCombinedWorkbook`経路） | 29名 | `form_capacity`（2-5/2-6両方要求） |
| `exportAnnualClosingBook_capacityExceeded_writesNothing` | `exportAnnualClosingBook`（`buildAnnualClosingWorkbook`→`generateActivityFormSheets`経路） | 費用あり11名 | `form_capacity` |

`exportAllFormsForProjects`・`exportAnnualClosingBook`の経路検証のため、`setUp()`へ`BudgetAllocationMapper`・`YearlyBudgetIncomeMapper`のMockitoモックを追加し、`findByFiscalYear`が空リストを返すようスタブした（`populateBudgetAllocationIncome`・`populateForm23`が内部で参照するため）。DB・実データへの書き込みは一切ない。

### 受入確認（P4指示3項目）

| 受入確認項目 | 結果 |
|---|---|
| 1. `exportForm25`29人、`exportForm26`11人、all/annualの各超過ケースで固定コード例外と`out.size()==0`を確認する | 対応済み（4テストとも成功） |
| 2. Controller既存テストは維持し、`mvnw.cmd test`全件成功を確認する | 対応済み（下記「テスト結果」参照、既存Controllerテストは無変更） |
| 3. Docker DB・host MySQL・原本xlsxへ追加、更新、削除をしない | 対応済み（全テストMockito、DB接続なし） |

## CCクルー再レビュー結果（P4指示どおり3観点で再実施）

| 観点 | 担当 | 結果 |
|---|---|---|
| (a) Excel図形・OOXML | CCクルーA | **採用**。原本drawing1.xmlを独立に直接パースし、8個(stray)+4個(keep: 成年男子/遠征試合のみ)=12個という調査結論をソースファイルレベルで完全一致確認。本体コード無変更・テストの整合性も確認。 |
| (b) 人数境界と全出力経路 | CCクルーB | **採用**。4テストとも例外コードと0バイトの両方を検証、`buildCombinedWorkbook`・`buildAnnualClosingWorkbook`双方の実際の呼び出し経路を通過することをソースコードと実行結果で確認。軽微な確認事項として「フル`mvn test`実行での最終検証を推奨」との付記があったが、これは本報告のとおりCC側で別途フル実行し完了済み。 |
| (c) 金額・原本/DB非干渉 | CCクルーC | **採用**。`ExcelExportService.java`・原本xlsx・schema.sql・mapper・Controller・テンプレートいずれも無変更を確認。テストは全てMockitoでDB接続なし。バージョン更新判断も`docs/PROJECT_RULES.md`に照らして妥当と判断。 |

3クルーとも「総合判定: 採用」、修正が必要な指摘は0件だった。

## テスト結果

- **`.\mvnw.cmd -q -DskipTests compile`**: 成功。
- **`ExcelExportServiceCycle32Test`単体**: 15件成功（新規4件・改修2件を含む）。
- **`mvn test`（Docker pilot `db`コンテナへ、テスト専用Mavenコンテナを`budget-pilot-net`へ参加させてフル実行、認証情報はチャット非表示）**: 全テストクラス・成功（exit code 0、失敗0・エラー0）。`ActivityControllerExportCapacityTest`・`ExportControllerCapacityTest`など既存Controllerテストも無変更のまま全件成功を確認。

## Docker DB・host MySQL・原本xlsxを変更していない証拠

- Take2で追加・変更したテストはすべて`ReflectionTestUtils.setField`によるMockito直接注入方式（`@SpringBootTest`不使用）で、DataSource・Spring Contextへは一切アクセスしていない。
- `git diff`で`src/main/java`・`src/main/resources/excel`・`src/main/resources/schema.sql`・`src/main/resources/mapper`はすべて差分ゼロを確認。
- 変更ファイルは`src/test/java/.../ExcelExportServiceCycle32Test.java`と`src/main/resources/application.properties`（`app.version`のみ）の2件。

## commit / version

- `app.version`: `v1.0.8` → `v1.0.9`
- `target/classes/application.properties`の`app.version=v1.0.9`とsource側の一致を確認済み。
- commit hash（本体）: `3576621`
- commit hash（docs）: `508b666`

## 未確認事項

- P4指示の受入確認3「Docker年度末出力でkeepケースの内側選択丸が残ることを確認」は、CCクルーAによる原本ファイルの直接パースで結論を独立検証したが、Docker pilotから実際に`targetCategory=成年男子`のテスト活動を出力してExcelを再検証する作業は、テスト用データをpilot DBへ作成することになるため今回は実施していない（P2/Take2共通の「Docker pilot DBへ参加者や費用を作成してはいけない」という制約を優先した）。P4での再検証時、同様の制約下でどこまで実データ検証を行うかは、P4の判断に委ねる。
