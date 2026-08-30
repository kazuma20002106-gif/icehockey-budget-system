# [C38: CC(P3) ⇒ Dex(P4) Take2] 様式2-4選択丸の復元

作成: CC (P3) / 2026-08-31
対象: `docs/handoff/P4_Rollback/cycle_38_official_template_migration_stage2.md`
CCクルー利用判断: 不使用（座標の実測・機械的な図形コピー1点に絞った軽微な差分のため、単独実装＋自動テストで代替）

## 0. 結論

指示どおり、Kazumaxが丸を追加して保存した最新の公式原本から12個の選択丸を実測し、座標・サイズ・線・塗りをそのまま`src/main/resources/書類.xlsx`（選手強化費2-4シート）へ機械的に複製した。新規に座標計算した丸は一切ない。既存の`pruneTemplateEllipses24Side`（keep判定ロジック）・`pruneStrayEllipses24`（印刷範囲外の未使用図形削除）はコード変更なしで正しく機能する。mvn test全148件成功。

## 1. 移植元・移植先の確認

- 移植元: `C:\Users\kazum\OneDrive\デスクトップ\アイスホッケー書類ツール_v1.00 変更点_20260824\Files\①宮崎国スポ強化戦略プロジェクト.xlsx`
  - SHA-256（今回時点）: `45d806851ca803035b7f28dc0aceeb70cd27170041e44f6010dc82a0c615bb3c`（Kazumaxが丸を追加・保存した後のファイルのため、Take1時点のSHA-256とは異なる。ファイルサイズも133,462→118,906バイトへ変化している）。
  - 移植先: `src/main/resources/書類.xlsx` の `様式２－４　事業実施・実績報告書（選手強化費）`

## 2. 12 anchorの実測・照合結果

移植元のdrawing1.xmlをPythonで直接解析し、以下12個のanchor（0-indexed、`prstGeom=ellipse`）を確認した。P4差し戻し文書に記載された座標と完全一致。

| 面 | anchor(from col,row) |
|---|---|
| 左（PROJECT行=7） | (5,7) 強化練習, (12,7) 遠征試合 |
| 左（CATEGORY行=10、成年） | (5,10) 成年男子, (12,10) 成年女子 |
| 左（CATEGORY行=11、少年） | (5,11) 少年男子, (12,11) 少年女子 |
| 右（PROJECT行=7） | (22,7) 強化練習, (29,7) 遠征試合 |
| 右（CATEGORY行=10、成年） | (22,10) 成年男子, (29,10) 成年女子 |
| 右（CATEGORY行=11、少年） | (22,11) 少年男子, (29,11) 少年女子 |

各anchorの`<xdr:sp>`要素（`xfrm`のoff/ext、`prstGeom prst="ellipse"`、`ln w="38100"`、`noFill`、スタイル参照）を`xml.etree.ElementTree`でシリアライズし、そのままのXML文字列としてアプリ内`書類.xlsx`のdrawing1.xmlへ追加した。手入力・座標の再計算は一切行っていない。`cNvPr`のid属性のみ、アプリ側drawing.xml内の既存id（1〜13の印刷範囲外装飾図形）と衝突しないよう14〜25へ振り直した（Excelの仕様上、同一drawing内でid重複はファイル破損リスクがあるため）。

## 3. 移植後の検査結果

Python（`xml.etree.ElementTree`、production同等のcol/row範囲フィルタ）で、移植後の`src/main/resources/書類.xlsx`のdrawing1.xmlを直接検査した。

- 印刷範囲内LEFT（col4-17）: ellipse 6個
- 印刷範囲内RIGHT（col21-34）: ellipse 6個
- 印刷範囲外stray（col37-39, row10-17）: ellipse 8個（Cycle 38 Stage2の既存装飾図形。今回変更していない）
- 合計anchor数: 24個（新規12＋既存12）

いずれもP4指示の想定どおり。

## 4. 実出力での4ケース＋単独出力検証（自動テスト）

`ExcelExportServiceTest.form24Template_allNameCategoryCombinations_selectExactlyOneEllipsePerSelectedSide`で、活動名2種(強化練習/遠征試合)×種別4種(成年男子/女子/少年男子/女子)×左右2面の全16組合せを検証し、いずれも「選択面に丸ちょうど2個（活動名1個＋種別1個、`classifyTemplateEllipse24`の分類とも一致）・反対面0個・印刷範囲外0個」であることを確認した。

`ExcelExportServiceCycle32Test.exportForm24_keepMatchingSelectionCircle_survivesStrayPruning`で、単独出力（強化練習×成年男子）の場合にLEFT側2個・RIGHT側0個・stray側0個であることも確認した。

P4指示の「強化練習×成年男子」「遠征試合×成年女子」「強化練習×少年男子」「遠征試合×少年女子」の4ケースは、上記16組合せテストに包含されている（全組合せを網羅しているため）。

## 5. 未実施: 目視での重なり確認

Dex指示「丸の中心が対象文字の上に重なり、隣の文字・罫線へずれていないことを、生成Excelを目視確認する」は、**CCの環境にExcel・LibreOffice等の描画可能なソフトウェアがないため未実施**。代わりに以下の間接的な確認を行った。

- 移植した12個のanchorは、移植元ファイル（Kazumaxが丸を追加した実物）からoff/ext（位置・サイズ）を一切変更せずそのままコピーしたものであるため、移植元で正しく重なっていた丸は移植先でも同じ相対位置関係を保つ。
- P4差し戻し文書に「新原本でも対象文字は同じ左右位置・行にあることをP4が実ファイルで再照合済み」と明記されているため、対象セルの位置自体は変わっていない。

**Kazumax確認レベル: 軽い確認。** 実際にExcelで開き、12丸のうち任意の数ケースで丸が対象文字（「強化練習」「成年男子」等）にきれいに重なっていることを一度目視いただきたい。

## 6. 検証結果

- `.\mvnw.cmd -q -DskipTests compile`: 成功。
- `mvn test`（Docker pilot、`maven:3.9.16-eclipse-temurin-17`コンテナを`budget-pilot-net`へ参加させ実行。ホストDB非接続）: **全20テストクラス・148件、失敗0件、エラー0件で成功（exit code 0）**。
- `target/classes/application.properties`の`app.version=v1.03`が一致することを確認。

## 7. 変更ファイル一覧

```
src/main/resources/書類.xlsx（選手強化費2-4シートのdrawing1.xmlへ12丸追加のみ。他のシート・値は無変更）
src/main/resources/application.properties（v1.02→v1.03）
src/test/java/.../service/ExcelExportServiceCycle32Test.java（丸0個→2個の期待値へ復元）
src/test/java/.../service/ExcelExportServiceTest.java（16組合せテストを丸0個→正しい選択検証へ復元）
docs/handoff/P3_CC_to_Dex/cycle_38_official_template_migration_stage2_take2.md（新規、本報告）
```

外部の公式原本 `①宮崎国スポ強化戦略プロジェクト.xlsx` は読み取り専用でアクセスしただけで、一切変更していない。DB・既存データ・金額計算・2-2-1/2-5/2-6/2-7・print area/scaleは変更していない。

## 8. commit / version

- `app.version`: `v1.03`。
- commit: `73af042`（"[v1.03] Cycle 38 Stage2 Take2: 様式2-4選択丸を実測移植で復元"）
