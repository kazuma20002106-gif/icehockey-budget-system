# Cycle46 残る受入試験 Take2（合成データのみ、既存DB/volume/backup非接触）

受領56 `docs/handoff/P4_Dex_Review/cycle_46_restore_integrity_take2.md`。`app.version=v1.25→v1.26`。

## 範囲の確認

本Takeでは既存の`budget-system-db-1`・`budget-pilot-db-data`・既存backupsへ一切接続・読取・変更していない。使用したのは今回新規に起動し試験後すぐ削除した使い捨てMySQLコンテナ（`cc-take2-remaining-mysql`、合成データのみ、既存volume非共有）のみ。復元・DB構造・製品コードの修正も行っていない。

## 1. T2相当: 複数参加者（自家用車+高速代＋公共交通機関＋宿泊費）

`Cycle46Take2RemainingAcceptanceTest#realHttpSave_multipleParticipantsWithTollAndAccommodation_form26CellsSeparatePerParticipant`

- 実HTTP保存で、1人目(自家用車・交通費9720円+高速代4000円・宿泊費8000円)と2人目(公共交通機関・交通費6200円・宿泊費8000円)を同一活動へ登録。
- 実HTTP出力(様式2-6)の生成xlsxを直接読み取り、1人目の旅費セルは9720円（高速代非包含）、2人目の旅費セルは6200円、合計セルは15920円（2人分の交通費合計、高速代非包含）であることを確認。`populate26`の1人あたり3行ブロック（`startRow=9, block=3`）を実測で確認した。

## 2. ふるさと2-3例示行問題の根本原因を自動テストで再現（根拠整理）

`Cycle46Take2RemainingAcceptanceTest#furusatoKnownCategoryAllocation_annualExport_throwsUncaughtIllegalStateException_notSafeRedirect`

- ふるさと(区分3)の活動を1件実在させた上で、既知4区分の1つ「成年男子」で内示額(300,000円)をBudgetAllocationへ投入（利用者が通常の予算内示入力画面から行い得る操作と同じ経路）。
- 実HTTP(`GET /activity/export/annual?budgetTypeId=3`)を呼び出すと、現状は**HTTP 500（Spring Bootの汎用JSONエラー）**で終わることを確認した。

根本原因（コード確認）:
- `writeForm23Section`は区分1(訓練費)・区分3(ふるさと)の両方に対して呼ばれ、内示額または決算額が1円でもあれば`findCategoryRow`で一致行を探し、見つからなければ`IllegalStateException`を投げる。
- 区分2(トップチーム)だけは`writeForm23Section`を呼ばず、`hasTopData`判定→`previewOut.setTopChumNote(...)`という「書込みをスキップしてpreviewへ注記するだけ」の救済処理を持つ。
- 区分3の様式2-3対象行(33行)は原本が「例）少年男子」という例示行のみで非例示行を持たないため、区分2と全く同じ状況（原本に正式な入力行がない）でありながら、区分3には区分2と同じ救済処理がない。
- `ActivityController#exportAnnual`には様式2-4の正式名称不一致・容量超過・費目非互換・高速代未確認等、複数のpreflightによる安全なredirectがあるが、この`IllegalStateException`を捕捉するpreflightは存在せず、未捕捉のままControllerへ伝播し、他の既知の非互換ケースのような案内付きredirectではなく、汎用的な500エラーとして利用者に到達する。

Take14報告（`cycle_46_remaining_acceptance.md`）の「既存の意図した安全停止」という記載は、本Take2の自動テストでの再現結果と合わせて訂正する。意図された安全停止ではなく、区分2の救済処理が区分3には及んでいない未対応ギャップであり、かつその未対応は安全なredirectではなく未捕捉の500という形で現れる。

## 3. 製品コードの修正案（未実装、Dex/Airへ判断を依頼）

指示（通番56）のとおり、例示行を無条件スキップして集計を欠落させる変更は行わず、製品コードの修正は実施していない。合成データでの確認結果をもとに、2案を整理する。

- **案A**: 区分3の33行は原本上そもそも他区分のようなカテゴリ別複数行を持たず、単一の集計行である。`findCategoryRow`によるカテゴリ名一致を要求せず、区分3では「例）」以外の最初の非例示行（本来は33行自体）へ常に集計値を書き込む仕様に改める。これにより、どの既知区分で内示額・決算額が入力されても集計を欠落させずに33行へ反映できる。
- **案B**: 区分2と同様に、区分3でも`writeForm23Section`の呼び出し自体をやめ、`hasTopData`と同様の判定＋`previewOut`への注記のみに留める（33行への自動書込みを諦める）。ただし区分3は区分2と異なり実際の集計対象行(33行)が存在するため、案Bは本来書き込めるはずの行への反映を放棄することになり、望ましくない可能性がある。

CCとしては案Aを推奨するが、製品仕様としての最終判断はAir(P1)/Dex(P2)に委ねる。いずれの案も本Takeでは実装していない。

## 4. 未着手・繰越事項

- 様式2-3の他行・2-5・2-7の個別セル照合、印刷プレビュー目視
- T3〜T5（宿泊費単独・複数活動組合せ等の追加ケース）
- NG-28各出力入口のpreflight/生成snapshot実証の網羅
- T7/T9（最終配布ZIP実物での実行）、引継ぎ更新BATの全体実操作
- 安全な復元機能そのものの実装（Air改訂設計・Dex再監査待ち）
- 燃料0円・高速のみの扱いは引き続きKazumax（利用者）回答待ち

## 5. テスト結果

`mvn test` 270件成功（失敗0・エラー0、使い捨てMySQLコンテナ使用、本番DB・volume・backupsは無停止・無変更）。試験後、使い捨てコンテナは削除済み。

## 6. 次担当Dex(P4)

上記1・2の実証結果と、3の修正案（案A/案B）についてご判断をお願いします。製品コードの修正・安全な復元機能の実装は、引き続きこのTakeでも行っていません。
