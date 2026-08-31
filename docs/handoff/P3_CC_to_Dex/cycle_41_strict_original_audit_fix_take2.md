# Cycle 41 Take2: 選手強化費様式2-4 原本一致是正 P3報告書

P4差し戻し（`docs/handoff/P4_Rollback/cycle_41_strict_original_audit_fix.md`）のNG-1・NG-2を是正した報告。**`ExcelExportServiceCycle41Test.java`のみを修正**（テンプレート・`ExcelExportService`本体・DB・保存・金額計算・他のテストは無変更、P4指示どおり）。

## Take1でP4が独立確認済みの内容（無変更のまま維持）

- D11/U11のテンプレート文字列が公式原本と完全一致（OOXML直接照合済み）。
- 修正前後で`書類.xlsx`は49 ZIPエントリ同一。変更されたのは`xl/sharedStrings.xml`と`xl/drawings/drawing1.xml`の2件のみで、残り47件はバイト一致。
- drawing1から除去された楕円は`(id=2,col=38,row=8)`, `(7,38,6)`, `(8,38,8)`, `(13,38,6)`の4個のみで追加・座標移動なし。
- `target/classes/書類.xlsx`がソース修正版とZIPエントリ内容一致、版番号もCC報告どおり一致。
- DB・Mapper・保存・金額計算・出力ロジック本体への差分なし。

これらはTake2で一切変更していない。

## NG-1是正: 実生成帳票でU11も検証

`ExcelExportServiceCycle41Test.exportForm24_realGeneratedOutput_hasOriginalHeaderTextAndNoStrayEllipses`に、D11と同じ完全一致検証をU11（生成出力シートのrow10,col20セル）へも追加した。

- D11・U11はいずれも`populate24Side`/`clearSide24`のどちらからも書込み・クリア対象になっていない静的な様式見出しであり、左面のみ活動を書き込む単独出力でも右面が空欄化される中でU11のテキスト自体は変化しない設計であることをコードで確認した上で、実際に生成した出力ブックのU11セル値を直接検査し、`成年男子　　・　　成年女子\n\n少年男子　　・　　少年女子`と完全一致・`□`不在であることを確認した。

## NG-2是正: 実生成帳票の余剰楕円検査をcol37-39・row6-17全体へ拡張

同テストの楕円検査範囲を、これまでのrow6-9限定から**col37-39・row6-17全体**へ拡張した。

- row6-9: 今回のCycle 41で除去した余剰4個が実出力にも存在しないこと。
- row10-17: 既存の`pruneStrayEllipses24`（変更していない既存ロジック）が単独出力でも必ず1回呼ばれ、この範囲の想定8個を削除する設計であることをコードで確認した上で、実際の生成出力に対しても0個であることを直接検査した。

これにより、テンプレート単体を見る`ExcelExportServiceTest`の16組合せテスト（row6-17）と、実際の生成パイプラインを通した`ExcelExportServiceCycle41Test`のE2E検査（row6-17）の両方で、同一範囲が一致して確認される状態になった。

## テスト結果

1. `ExcelExportServiceCycle41Test`単体をDocker pilotネットワーク内（`maven:3.9.16-eclipse-temurin-17`、db=pilot MySQL）で非quietモードで実行し、**Tests run: 1, Failures: 0, Errors: 0**（U11検証・row6-17全体検証を含めて成功）。テスト後、`projects`テーブルに`テスト会場41`を含むレコードが0件であることを直接SQLで確認し、`@Transactional`によるロールバックが機能していることを確認した。
2. プロジェクト全体の`mvn -B test`をDocker pilotネットワーク内で実行し、**全件成功、失敗0・エラー0**（`MVN_EXIT_CODE=0`）。ホストDBには一切接続していない。
3. `target`を削除後`.\mvnw.cmd -q -DskipTests compile`を実行し、`target/classes/application.properties`の`app.version`が`v1.08`であることを確認した。

## P4指摘の補足事項について

P4が言及した「ローカルシェルに`SPRING_DATASOURCE_URL`が未設定でDataSource初期化に失敗した」旨はDex側の検証環境設定の問題であり、CC側では常にDocker隔離コンテナへ環境変数を明示的に渡して実行しているため、Take2でも同じ手順（`docker run --network budget-pilot-net -e SPRING_DATASOURCE_URL=... -e SPRING_DATASOURCE_USERNAME=... -e SPRING_DATASOURCE_PASSWORD=...`）で問題なく実行できることを確認した。

## 版番号・commit

- `app.version`: `v1.07` → `v1.08`（テストコード変更に伴う更新）。`target/classes/application.properties`との一致を確認済み。
- 変更ファイル: `src/test/java/.../ExcelExportServiceCycle41Test.java`（U11検証追加・row6-17範囲拡張のみ）、`src/main/resources/application.properties`、本報告書、`CURRENT_STATUS.md`。テンプレート(`書類.xlsx`)・`ExcelExportService.java`・他のテストファイルは無変更。
- commit hash: （このコミットの直後に追記コミットで記載）
