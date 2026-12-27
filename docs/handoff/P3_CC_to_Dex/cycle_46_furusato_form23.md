# Cycle46 NG-39是正: ふるさと様式2-3安全停止 実装完了報告（通番61 CC(P3) ⇒ Dex(P4)）

## 範囲

- 起動: `[61: C46: Dex(P2) ⇒ CC(P3)]`。実装契約: `docs/handoff/P2_Dex_to_CC/cycle_46_furusato_form23.md`。設計: `docs/handoff/P1_Air_Blueprint/cycle_46_furusato_form23.md`。
- `app.version=v1.27→v1.28`。
- 変更対象: `ExcelExportService.java`（製品コード）、`ExportController.java`（製品コード）、`ActivityController.java`（製品コード）、`export/year_setup.html`・`activity/list.html`（テンプレート）、新規テスト`Cycle46Furusato23SafetyTest.java`、既存テスト`Cycle46Take2RemainingAcceptanceTest.java`の該当テスト1件を是正後の回帰確認へ更新。
- 利用者の実DB（`budget-system-db-1`）・volume・backupsへは一切接続していない。検証はすべて使い捨て隔離MySQLコンテナ（`mysql:8.4.11`、ホスト専用ポート、検証後`docker rm -f`で完全削除）上の合成データのみで実施した。

## 1. 実装内容

### 1.1 新設した専用検査・専用例外（二重定義禁止）

- `ExcelExportService.Form23Unsupported`（静的内部クラス）: 1件の区分・種別について書込める正式な種別行がないことを表す。`budgetTypeLabel`, `targetCategory`, `hasAllocated`, `hasDecided`のみを保持し、金額は含めない。
- `ExcelExportService.Form23UnsupportedSectionException`（`RuntimeException`）: `List<Form23Unsupported> items`を保持。
- `preflightForm23Compatibility(int fiscalYear, List<Integer> projectIds)`（public, 読み取り専用）: `populateForm23()`/`writeForm23Section()`/`findCategoryRow()`と完全に同一の判定ロジックを共有する。内部で以下の共有ヘルパーを使用し、二重定義を避けた。
  - `aggregateDecidedCostsByTypeAndCategory()`: `populateAnnual221()`から抽出した共有集計ロジック（budgetTypeId・種別ごとの決算額集計、費目適合性検査込み）。`populateAnnual221()`もこのヘルパーを呼ぶよう書き換え、集計ロジックの二重定義を解消した。
  - `buildAllocatedByKey(int fiscalYear)`: `populateForm23()`も同じヘルパーを呼ぶよう書き換えた（旧実装はメソッド内にインライン重複していた）。
  - 区分1（選手強化費, 25〜28行）・区分3（ふるさと, 33行。原本は例示行のみ）の両方を検査し、該当する不適合を**すべて集めてから一括で例外化**する（1件見つけて即停止ではなく、利用者が一度で全体像を把握できるようにする：F23-3対応）。
- `writeForm23Section()`の既存の`throw new IllegalStateException(...)`は`throw new Form23UnsupportedSectionException(...)`（単一要素）に置き換えた。メッセージ内容・判定条件（`allocated==0 && decided==0`は対象外）は変更していない。

### 1.2 呼び出し箇所（Dex契約の4経路すべて）

| 経路 | 追加した呼び出し位置 | 不適合時の挙動 |
|---|---|---|
| `ExportController.yearPreview`(`POST /export/year/preview`) | `preflightTollOnlyParticipants`直後、`buildAnnualPreview`呼び出し前 | `redirect:`で`/export/year/setup?...&error=form23_unsupported` |
| `ExportController.yearDownload`(`POST /export/year/download`) | `preflightTollOnlyParticipants`直後、Content-Type/ヘッダ設定・`exportAnnualClosingBook`呼び出し前 | `response.sendRedirect`で同上。レスポンスは未コミットのため安全 |
| `ActivityController.exportAnnual`(`GET /activity/export/annual`, legacy直URL) | `preflightTollOnlyParticipants`直後、`exportAnnualClosingBook`呼び出し前 | `response.sendRedirect`で`/activity?error=form23_unsupported` |
| `ExcelExportService.buildAnnualClosingWorkbook`（Service内部） | 既存preflight群（`preflightOfficialProjectNames`→`preflightAnnualFormCompatibility`→`preflightTollConfirmation`→`preflightTollOnlyParticipants`）の直後、原本読込前 | Service内最終防御として同じ専用例外で安全停止。legacy経路や直接Service呼び出し時でも未捕捉にならない |

`ExportController.yearSetup`（`GET /export/year/setup`）には、既存の`annual_form_incompatible`と同じパターンで、`error=='form23_unsupported'`時に同じ絞り込み条件から読み取り専用で`preflightForm23Compatibility`を再実行し、`form23Unsupported`（対象区分・種別・内示額/決算額有無のリスト）をモデルへ渡す処理を追加した。URLには固定エラーコードのみを載せ、活動名・種別名・金額は一切含めない（F23-6）。

`buildCombinedWorkbook`（まとめて出力・様式2-2のみ含む経路）は様式2-3(`SHEET_23`)を含まないことをコードで確認し、対象外とした（F23-5: 通常出力への非影響）。

### 1.3 テンプレート

- `export/year_setup.html`: `error == 'form23_unsupported'`ブロックを追加。対象区分・種別・内示額/決算額有無の一覧と、日本語案内（「金額・登録データは変更されていません」「提出先の記載ルールを確認のうえ、管理者へ連絡してください」）を表示。
- `activity/list.html`: 同エラーコードの静的な日本語案内ブロックを追加（既存の`annual_form_incompatible`等と同じ簡潔パターン）。

### 1.4 F4（同一トランザクション／snapshot）対応

- 既存調査で、ダウンロード経路の`exportAnnualClosingBook`には`@Transactional(readOnly = true)`が付与されている一方、プレビュー経路の`buildAnnualPreview`には同注釈が**欠落**していることを発見した。これはNG-39着手前からの既存のギャップであり、Dex契約のF4要求（Controller事前確認後の対象額変更に対しても、Service内の検査と生成が同一の実トランザクション／snapshotであること）を満たすため、`buildAnnualPreview`に`@Transactional(readOnly = true)`を追加した（自己呼出しではなく、Controllerから呼ばれる公開メソッド自身への付与のため、Springプロキシは正しく適用される）。
- これにより、プレビュー・ダウンロードいずれの経路でも、`buildAnnualClosingWorkbook`内部の全preflight（NG-39含む）とpopulateForm23等の実書込みが単一スナップショット内で実行される。
- Controller側の早期preflight呼び出しと、Service内部最終防御の呼び出しは別トランザクションになる（既存の他preflight群と同じ許容された窓であり、NG-39固有の問題ではない）。この窓で競合が起きた場合は、Service内部の最終防御（`buildAnnualClosingWorkbook`内の`preflightForm23Compatibility`呼び出し、または`writeForm23Section`自体の専用例外）が、ストリームへバイトを書き込む前に安全停止する。ダウンロード経路でヘッダ設定後にこの最終防御が作動した場合、既存の`preflightAnnualFormCompatibility`等と同じく未捕捉の例外としてHTTP 500で終わる可能性は残るが、これは本是正範囲外の既存仕様（コメントで明記）であり、金額の欠落や誤記載には至らない。

## 2. 検証結果（使い捨て隔離コンテナ、合成データのみ）

新規`Cycle46Furusato23SafetyTest.java`（6件）で、Dex契約の受入対応表F1〜F5・Air BlueprintのF23-1〜F23-6を検証した。

- **F23-1（決算のみ）**: legacy `/activity/export/annual`・`/export/year/download`・`/export/year/preview`の3経路すべてでHTTP 500にならず、最終的に日本語の安全停止案内画面（200）が表示されることを実HTTPで確認。
- **F23-2（内示のみ）**: ふるさと活動が1件も存在しない年度に内示額のみ登録し、区分1へ絞り込んだ場合・`all_year`の場合の両方で、年度全体のふるさと内示額が原因で安全停止することを確認（既知の制約どおり、区分絞り込みでも巻き添えになる）。
- **F23-3（複数種別）**: 成年男子・少年女子の2種別が同時に不適合な場合、`preflightForm23Compatibility`を直接呼び出し、1回の`Form23UnsupportedSectionException`に両方が漏れなく集められることを確認（`items.size()==2`）。
- **F23-4（金額0）**: 内示額0・決算額0のふるさと活動は安全停止せず、通常どおりxlsxが出力されることを確認。
- **F23-5（通常出力への非影響）**: 決算額のある同じふるさと活動について、様式2-3を含まない単体出力（`/activity/{id}/export?form=2-4`）は影響を受けず正常終了することを確認。
- **F23-6（URL安全性・専用例外）**: リダイレクトURLに種別名・活動名・金額が一切含まれず、固定エラーコード`form23_unsupported`のみが付与されることを確認。Service直接呼び出しでも広いIllegalStateExceptionではなく`Form23UnsupportedSectionException`が送出されることを確認。

既存の`Cycle46Take2RemainingAcceptanceTest`内の旧再現テスト（「ふるさとの既知カテゴリ内示額は未捕捉のHTTP 500になる」ことを実証していたテスト）は、本是正により前提が変わったため、是正後の回帰確認（HTTP 500にならず安全停止案内が表示されること）へ更新した。

`mvn test`: **278件成功**（既存272件＋新規6件、失敗0・エラー0）。使い捨てコンテナは検証後`docker rm -f`で完全削除し、本番`budget-system-app-1`/`budget-system-db-1`・volume`budget-pilot-db-data`の無停止・無変更を確認した。

## 3. 対象外・未実施

- 復元機能（NG-38）: 別Blueprint・別通番（通番53/64）で進行中、本報告の対象外。
- ふるさと等の正しい記載方法（例示行書換えの可否、複数種別時の按分等の提出ルール）自体の確定: 利用者確認待ち（Air Blueprintに明記のとおり）。本是正は「誤出力を防いで安全に停止する」ところまでが範囲。
- プレビュー画面のHTML詳細（内示額/決算額の個別表示デザイン）の見た目確認は自動テストのみで、実ブラウザでの目視確認は未実施。

## 4. 次担当Dex(P4)

レビューをお願いします。
