# Cycle46 Take14 P3報告（安全な範囲での残る受入試験）

対象: `docs/handoff/P4_Rollback/cycle_46_toll_expense_take13.md`（Take13差し戻し）。
`app.version=v1.23→v1.24`。

## 範囲の確認

Take13差し戻し（NG-38、重大な復元不具合）を受け、本Take14では**復元・DB構造・製品コードの修正を一切行っていない**。Air(P1)の復元整合性設計（通番47）およびDex(P2)の事前監査を経るまで、その是正には着手しない方針を維持する。

Take14で実施したのは、Dex(P4)差し戻し本文「帳票・残作業」節が明示した次の2点のみで、いずれも復元・DBリストア・既存コードパスを変更しない、読み取り専用の実HTTP/実Excel検証である。

1. 様式2-6の通常ケース（燃料代>0円 かつ 有料道路代>0円）で、生成されたxlsxの旅費セルが交通費のみ（有料道路代を含まない）であることの実証。
2. 年度末総括「様式２－２」のシート間参照数式を、区分1（選手強化費・Take13でQ17を検証済み）だけでなく区分3（ふるさと・AE17）でも実HTTP出力＋実Excel数式評価で確認。

## 1. 様式2-6通常ケース: 旅費セルは交通費のみ（有料道路代を含まない）を実証

`Cycle46Take14RemainingAcceptanceTest#realHttpSave_thenRealHttpForm26Export_transportCell_excludesTollEvenWhenFuelCostPresent`

- 実HTTP(`POST /activity/save`)で、区分1「強化練習」に交通費9720円＋有料道路代2件（4000円+3500円、`tollStatus`既定値CONFIRMED）を保存。
- 実HTTP(`POST /export/download`、`exportType=2-6`)で様式2-6単独出力をダウンロード。
- 生成xlsxをApache POIで開き、`ExcelExportService#populate26`が書き込む個人別旅費セル(0-indexed row=9, col=19)と合計セル(row=39, col=19)の両方を直接読み取り、いずれも9720円（交通費のみ）で一致し、有料道路代7500円分を含まないことを確認した。

これにより、Take13までは「燃料0円・高速のみ」の例外ケースでの安全停止確認が中心だった2-6まわりの検証を、**通常ケース（燃料・高速ともに>0円）での実際の出力値**まで広げた。`form26TransportCost`（toll非合算設計）が実際の帳票値として正しく反映されることを実データで確認した。

## 2. 年度末総括「様式２－２」のAE17（ふるさと経由）も実HTTP出力＋実Excel数式評価で確認

`Cycle46Take14RemainingAcceptanceTest#realHttpSave_furusatoBudgetType_thenRealHttpAnnualExport_sheet22OverviewAE17_matchesIndependentCalculation`

- 区分3（ふるさと）の新規活動は`ActivityController#save`の既存制約（「選手強化費（区分1）以外の新規活動は登録できません」、Cycle38 Stage1由来、本Take14の対象外・変更しない）により実HTTP保存経路を使えないため、ここだけはMapper（Project/Member/ProjectParticipant/Expense/ExpenseToll）で直接投入した。出力側は引き続き実HTTP・実Excelで検証している。
- `targetCategory`は既知の4区分（成年男子等）を設定していない。ふるさとの様式2-3下部表（33行、カテゴリ別の行を持たない単一行）に既知区分を設定すると`writeForm23Section()`が一致行なしで例外停止する（既存の意図した安全停止であり、本Take14の対象外）。
- 実HTTP(`GET /activity/export/annual?budgetTypeId=3`)で年度末決算書類をダウンロードし、Apache POIの`FormulaEvaluator.evaluateAll()`で全数式を再評価。
- テンプレート実測のとおり、様式２－２のAE17が`'様式２－２－１　事業別決算書（ふるさと）'!J16`を参照する数式であり、評価結果が独立計算(9720+4000+3500=17220円)と一致。J17(=SUM(Q17:AK18))も同じ17220円で一致することを確認した。

これにより、Take13でQ17（選手強化費経由）のみ確認していた年度末総括シート間参照数式の検証を、AE17（ふるさと経由）にも広げた。X17（トップチーム活用、区分2）は`OFFICIAL_PROJECT_NAMES_BY_TYPE`の既存設計により新規活動自体が常に`UnsupportedBudgetTypeFormException`で安全停止する区分であり、年度末出力そのものに到達できないため検証対象外（既存の設計境界、Take13までの認識と同一）。

## 3. 未着手・繰越事項（変更なし）

Dex(P4)差し戻し本文で未完と明記された以下は、引き続き未着手。

- T2〜T5（複数参加者・公共交通・宿泊を含むケースの実HTTP/実Excel）
- 様式2-2-1（選手強化費以外）・年度総括2-2の他費目セル・様式2-3・2-5・2-7の個別セル照合、印刷プレビュー目視
- NG-28各出力入口のpreflight/生成snapshot実証の網羅
- T7/T9（最終配布ZIP実物での実行）
- 復元整合性の是正そのもの（Air(P1)設計→Dex(P2)事前監査待ち、本Take14では一切着手せず）

燃料0円・高速のみの扱いは、引き続きKazumax（利用者）回答待ちで安全停止を維持。

## 4. テスト結果

`mvn test` 268件成功（失敗0・エラー0、使い捨てMySQLコンテナ使用、本番DB・volumeは無停止・無変更）。

## 5. 次担当Dex(P4)

上記1・2の実証結果の確認と、47番（Air(P1)復元整合性設計）の進捗統合をお願いします。復元・DB・製品コードの修正は、引き続きAir→Dex(P2)の事前監査を経るまでCC側では着手していません。
