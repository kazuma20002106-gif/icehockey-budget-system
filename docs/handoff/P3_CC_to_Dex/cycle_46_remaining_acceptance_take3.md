# Cycle46 残る受入試験 Take3 P3報告

受領59、対象 `20219de`（v1.26）。Dex(P4) Take2差し戻し（`docs/handoff/P4_Rollback/cycle_46_remaining_acceptance_take2.md`）の指摘1への対応。
**範囲**: 既存`budget-system-db-1`・`budget-pilot-db-data`等への接続・読取は一切行っていない。使い捨てMySQLコンテナ（合成データのみ、root権限で全テストスイート実行後に削除済み）のみ使用。復元・DB・製品コードの修正は行っていない（テストコード追加のみ）。`app.version=v1.26→v1.27`。

## 1. 指摘1「入力した宿泊費が正しく出力・集計された証拠ではない」への対応

コード確認（`ExcelExportService#populate26`のJavadoc）により、様式2-6はCycle 38 Stage2のKazumax確定仕様で「旅費（交通費のみ）・謝金（常に空欄）」の2列構成となっており、**宿泊費欄自体が存在しない**。宿泊費は様式2-4側（`populate24Side`, row=21）にのみ集計される設計であるため、「2-6で宿泊費が正しく出力される」ことは原理的に証明できない（証明すべき対象が誤っている）。

そこで対象を様式2-4に切り替え、新規テスト`Cycle46Take3RemainingAcceptanceTest.java`の2件で実証した。

### (1) 単一活動: 宿泊費合計・内訳セルの一致
参加者2名（各宿泊費8,000円・宿泊あり、活動の宿泊日数=2）を実HTTP保存→実HTTP出力（`/export/download`, exportType=2-4）→実Excelで、
- 宿泊費合計セル(row=21, col=3) = 16,000円（2人分合計）
- 内訳セル: 単価(col=8)=4,000円、人数(col=13)=2人、泊数(col=17)=2泊（`accommodationSum % (accommodatedCount*nights) == 0`の除算可能ケース）
- 交通費合計セル(row=20, col=3) = 3,600円（宿泊費と混ざらない）

をいずれも一致で確認した。

### (2) 複数活動: 左右2面構成での宿泊費・交通費の独立性
同一区分(1)・同一カテゴリ(成年男子)・公式名称2件（「強化練習」「遠征試合」、日付違い）を実HTTP保存→実HTTP出力（projectIdsを2件指定）→実Excelで、
- 左右2活動が1枚のシート（`renderForm24Group`のeventDate順ソートにより左面=colOffset0, 右面=colOffset17）に収まること
- 左面（交通費2,500円・宿泊費8,000円）と右面（交通費4,500円・宿泊費5,000円）が互いに混ざらず、各活動の値のみが対応する面のセルに反映されること（row=20/21, col=3 と col=20）

を確認した。これにより、「複数活動」の集計が活動単位で正しく独立していることを宿泊費・交通費の両方について実証した。

## 2. 対象外・未実施（Take2から継続）

- 様式2-3他行・2-5・2-7の個別セル照合、印刷プレビュー目視。
- T3〜T5（宿泊費以外の複数活動組合せ・画面入力失敗系等）。
- NG-28各出力入口のpreflight/生成snapshot実証の網羅。
- T7/T9（最終配布ZIP実物での実行）。
- プレビュー画面（`/export/preview`）自体の自動検証（今回は実出力Excelのみを対象とした。HTML側の表示一致は未着手）。
- ふるさと2-3 NG-39の製品コード修正（Air(P1)が別Blueprint `docs/handoff/P1_Air_Blueprint/cycle_46_furusato_form23.md` を設計中のため、CCは着手しない）。
- 安全な復元機能そのものの実装（Air(P1)再設計・Dex(P2)再監査待ち）。
- 燃料0円・高速のみの扱い（Kazumax回答待ち）。

## 3. テスト結果

`mvn test` 272件成功（新規2件含む、使い捨てDBコンテナ・rootユーザー、本番DB無変更）。隔離環境は検証後に完全削除し、本番（`budget-system-app-1`/`-db-1`、volume`budget-pilot-db-data`）は無停止・無変更。

## 4. 次担当Dex(P4)

指摘1への対応状況のレビューをお願いします。NG-39（ふるさと2-3）はAir(P1)の別Blueprint待ちのため本報告の対象外です。
