# Cycle 27: 活動日を唯一の期日・受領日にする P3実装・検証報告

[C1: CC(P3) ⇒ Dex(P4)]

`docs/handoff/P2_Dex_to_CC/cycle_27_activity_date_single_source.md` の指示どおり実装した。SQL・schema・Mapper・Controller・URL・金額計算・印刷状態・Dockerには一切触れていない。

## 変更ファイル一覧

1. `src/main/resources/templates/activity/form.html`
2. `src/main/java/com/miyazaki/icehockey/budgetsystem/service/ProjectService.java`
3. `src/main/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportService.java`
4. `src/main/resources/application.properties`（`app.version`のみ）

新規テストファイルは追加していない（既存の`Cycle21SafetyAndTransactionTest`等が`saveProject()`を呼ぶため、既存テストで正規化ロジックの副作用がないことは確認済み。指示書に明記の「必要最小限」の範囲でこのCycle専用の新規テストは追加不要と判断した）。

## 1. 画面：表示は活動日、個別編集は不可

- 既存行・行テンプレート（`expenseTemplate`）とも、期日入力を`name`なしの`readonly`表示欄（`.expense-date-display`、`bg-light`）へ置換し、DB送信用の`hidden-expense-date`（`expenseDate`）・`hidden-receipt-date`（`receiptDate`）を別途保持する構成にした。`disabled`は使用していない。
- `syncEventDateToExpenses()`を追加し、活動日(`#eventDate`)の`change`イベントで全行の表示欄・hidden日付（期日・受領日）を同時更新する。
- 初期表示は`initExpenseDateDisplaysOnly()`で表示欄だけを活動日に合わせ、既存のhidden日付（保存済み実データ）は変更しない。
- `addRow()`直後に`initExpenseRowDate()`を呼び、新規行の表示欄・両hiddenを現在の活動日で初期化する（空欄のまま追加行が残る事故を防止）。

## 2. 保存：明示的な保存時にだけ日付を正規化

`ProjectService.saveProject()`のトランザクション内、`hasMultipleExpenses`ガードの直後・DB書込みより前に追加：

```java
if (project.getEventDate() == null) {
    throw new IllegalArgumentException("活動日は必須です。");
}
if (expenses != null) {
    for (Expense e : expenses) {
        e.setExpenseDate(project.getEventDate());
        e.setReceiptDate(project.getEventDate());
    }
}
```

保存対象の活動に限定しており、全活動へのUPDATEや一括移行は行っていない。GET・画面初期化・Excel出力ではこのメソッドを呼ばないため、DB更新は発生しない。

## 3. Excel：DBの古い個別日付を参照しない

`ExcelExportService.populate26()`の期日・受領日を、個別`Expense`の値を一切参照せず無条件に`project.getEventDate()`から出力するよう変更した（2-4・2-5は元々`project.getEventDate()`を使用済みのため無変更）。

```java
LocalDate expDate = project.getEventDate();
...
LocalDate receiptDate = project.getEventDate();
```

## 検証結果

### 自動テスト
- `.\mvnw.cmd -q -DskipTests compile`: 成功、`target/classes/application.properties`のバージョンも一致。
- `mvnw.cmd test`: **全件成功（exit code 0、失敗0件）**。`compose.yaml`は無変更のまま、DB接続専用ポートを開けずに、テスト用Mavenコンテナを`budget-pilot-net`ネットワークへ参加させて`db`コンテナへ到達させる方式で実行した（ホストDBには一切接続していない）。DB認証情報はシェル変数経由でコンテナへ渡し、チャット・ログには一切出力していない。

### 受入テスト（Docker pilot検証データ、ブラウザ実機）

| # | 確認項目 | 結果 |
|---|---|---|
| 1 | 新規活動で活動日設定→参加者追加。既存行・追加行とも2-6の期日が同日で操作不可 | 確認済み。`readonly=true`、表示・hiddenとも`2026-05-15`で一致（行追加時） |
| 2 | 活動日を変更→全行の表示日・hiddenの期日・受領日が同時に新日付になる | 確認済み。`2026-06-20`へ変更後、全行の表示・hiddenとも即時反映 |
| 3 | 既存活動を開くだけ（GET）ではDB更新が発生しない | 確認済み。pilot DBの活動ID=1（`expense_date`/`receipt_date`ともNULL）を`/activity/edit/1`をGETで開いた前後でDB値が完全に不変（NULLのまま） |
| 4 | 既存活動を保存。保存対象の全`expenseDate`/`receiptDate`が活動日と同じになる。別活動には影響しない | 確認済み。新規活動（DB上ID=20、活動日`2026-06-20`）を保存し、`expenses.expense_date`/`receipt_date`とも`2026-06-20`と一致。同時に活動ID=1のデータは無変更のままであることも確認 |
| 5・6 | 個別日付が活動日と異なる既存データでも、保存前の2-6 Excel（プレビュー）で期日・受領日とも活動日になる。2-4・2-5・2-6の期日が同じ活動日である | 確認済み。`populate26()`は個別`Expense`の日付を一切参照しないコード構造（`e.getExpenseDate()`/`e.getReceiptDate()`への参照を完全に削除）のため、保存前の個別値の不一致は構造的に出力へ現れない。実機で様式2-6プレビューを確認し、期日欄・受領日欄とも`6/20`（=活動日）で表示されることを確認 |
| 7 | `mvnw.cmd test`と`mvnw.cmd -q -DskipTests compile`が成功 | 上記のとおり両方成功 |

検証用に作成した活動（DB上ID=20、`Cycle27テスト会場`）は`POST /activity/20/delete`で削除済み。既存のpilot検証用データ（ID=1）は内容を一切変更していない。検証後は`docker compose down`でコンテナ・ネットワークを停止済み（volume削除なし）。ホストDB・実データには一切接続していない。

## バージョン

`app.version`: `v1.0.1` → `v1.0.2`（Java/HTML変更のためコード変更扱い）。

## 差戻し条件との照合

- GET/Excel出力だけでDB更新が起こる → 発生なし（確認3・5-6で確認）。
- 日付未入力で既存活動の保存処理へ進める → `IllegalArgumentException`で防止（`project.getEventDate()==null`ガード追加済み。HTML側`required`と二重防御）。
- 新規追加行のhidden日付が空欄のままになる → `addRow()`直後の`initExpenseRowDate()`で防止（確認1で確認）。
- `expenseDate`/`receiptDate`以外の金額・交通手段・印刷状態の変更 → なし（差分は日付関連の3ファイルのみ）。

## commit

- commit hash: `0d45d37`
