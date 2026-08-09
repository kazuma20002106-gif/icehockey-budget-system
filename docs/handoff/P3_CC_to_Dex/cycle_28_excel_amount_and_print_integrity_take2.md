# Cycle 28 Take2: NG-1・NG-2 局所修正報告

[C1: CC(P3) ⇒ Dex(P4) Take2]

`docs/handoff/P4_Rollback/cycle_28_excel_amount_and_print_integrity.md`のNG-1・NG-2のみを局所修正した。それ以外（Take1〜3の既存実装、申し送り事項の判断内容）には一切触れていない。

## NG-1: ロールバックテストを実DB検証へ書き換え

`YearlyBudgetIncomeServiceTest.saveAll_thirdRowFails_rollsBackFirstTwoRowsToo`から`Mockito`・`ReflectionTestUtils`を完全に除去した。

- budgetTypeId=1・2は実mapperで実際にDBへupsertが試みられ、3件目だけ存在しない`budget_type_id=999`にして`yearly_budget_income`の外部キー制約違反（`DataIntegrityViolationException`）を実際に発生させる。
- `PROPAGATION_REQUIRES_NEW`の物理トランザクション内で`saveAll`を呼び、例外後に別の物理トランザクションで対象年度（9002、実データと衝突しない仮の年度）の行数が0件であることを確認する。
- 指示どおり、テスト後に0円で上書きする「安全網クリーンアップ」は削除した（成功時は0件のはずであり、失敗を隠す危険があるため）。
- これにより「最初から書かれていないだけ」ではなく、「budgetTypeId=1・2が実際に書き込まれた後、3件目の失敗で本当にロールバックされた」ことを証明できるようになった。

## NG-2: 様式2-2 J8/J9の全区分NULL時clearCell化

`ExcelExportService.populateBudgetAllocationIncome`に`sumIfAnyPresent(Long, Long, Long)`を追加し、以下のロジックへ変更した。

```java
// 3区分すべてNULLならnull（呼び出し元でclearCell）。1区分でも非NULL（明示0含む）があれば合計を書く。
private Long sumIfAnyPresent(Long v1, Long v2, Long v3) {
    if (v1 == null && v2 == null && v3 == null) return null;
    return nzLong(v1) + nzLong(v2) + nzLong(v3);
}
```

様式２－２のJ8/J9は、これまでの`writeSafeNumericIfPresent`（常に数値、NULLも0扱い）から`writeNullableNumeric`（NULLなら`clearCell`）へ変更し、`sumIfAnyPresent`の結果をそのまま渡すようにした。各様式２－２－１（選手強化費／トップチーム／ふるさと）側のJ8/J9の実装（Take3時点で既にNULL/0を正しく区別していた）は変更していない。

## 受入確認（Docker pilot実機、3ケース）

### ケース1: 全区分NULL（負担金・その他ともすべて未入力）

| セル | 期待値 | 実測値 |
|---|---|---|
| 様式２－２ J8 | 空欄 | None ✅ |
| 様式２－２ J9 | 空欄 | None ✅ |

### ケース2・3: 明示0のみ／正数＋NULL混在

入力: 選手強化費(負担金0／その他NULL)、トップチーム(負担金NULL／その他0)、ふるさと(負担金5,000／その他NULL)。

| セル | 期待値 | 実測値 |
|---|---|---|
| 様式２－２ J8（0+NULL+5000、非NULLあり） | 5,000 | 5000.0 ✅ |
| 様式２－２ J9（NULL+0+NULL、非NULLあり） | 0 | 0.0 ✅ |
| 様式２－２－１選手強化 J8/J9 | 0 / 空欄 | 0.0 / None ✅ |
| 様式２－２－１トップ J8/J9 | 空欄 / 0 | None / 0.0 ✅ |
| 様式２－２－１ふるさと J8/J9 | 5,000 / 空欄 | 5000.0 / None ✅ |

3ケースとも期待どおりの値・NULL/0/正数の区別を確認した。検証後、負担金・その他収入は全区分とも空欄へ戻して原状復帰済み。

### ロールバックテスト（実DB、NG-1修正後）

`mvnw.cmd test`実行時、`saveAll_thirdRowFails_rollsBackFirstTwoRowsToo`を含む全件成功（exit code 0）。Docker pilot DBで、テスト用の仮年度（9002）に対してbudgetTypeId=1・2が実際に一度upsertされたあと、3件目の外部キー違反で全件（1・2含む）がロールバックされ、テスト終了時点で該当年度の行が0件であることをアサーションで確認した（安全網クリーンアップは削除済みのため、この0件確認がそのまま最終検証結果）。

## compile / test

- `.\mvnw.cmd -q -DskipTests compile`: 成功。`target/classes/application.properties`の`app.version`は`v1.0.3`のまま一致（今回は局所バグ修正のみのためバージョン変更なし）。
- `mvnw.cmd test`: 全件成功（exit code 0）。DB接続はDocker pilotの`db`コンテナへ、テスト用Mavenコンテナを`budget-pilot-net`ネットワークへ参加させて実行。ホストDBには一切接続していない。認証情報はチャット・ログに一切出力していない。

## 差分ファイル

- `src/test/java/com/miyazaki/icehockey/budgetsystem/service/YearlyBudgetIncomeServiceTest.java`（NG-1）
- `src/main/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportService.java`（NG-2、`populateBudgetAllocationIncome`と`sumIfAnyPresent`追加のみ）

Take1・Take2（J7）・Take3の他の実装、Controller・Mapper・schema・template・`app.version`は無変更。

## 申し送り事項（P4判断を継続）

- 2-4テンプレートの不審な図形8個: 前回のDex判断（「削除しない」）を踏襲し、今回も一切触れていない。
- Excel/LibreOfficeの印刷プレビュー目視確認: 引き続きこのサンドボックス環境では実施不能。前回同様、Kazumax実機でのリリースゲート確認をお願いしたい。

## commit

- commit hash: `809c33e`
