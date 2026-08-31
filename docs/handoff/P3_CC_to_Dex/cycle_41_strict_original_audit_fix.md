# Cycle 41: 選手強化費様式2-4 原本一致是正 P3報告書

Cycle 40後厳重監査（P4 NG）で発見された、選手強化費様式2-4のD11/U11改行喪失（`□`混入）と印刷範囲外の余剰図形4個を是正した。**対象は選手強化費様式2-4のD11/U11文字列とdrawing1の指定4楕円だけ**。DB・mapper・Controller・保存処理・金額計算・トップチーム/ふるさと/様式2-1〜2-3,2-5〜2-7・他drawing・既存データ・Docker volume・`.env`・配布ZIPには一切触れていない。

## 1. 変更前の必須実測

### 1-1. シート特定
公式原本 `②【報告様式】R7-宮崎国スポ強化戦略プロジェクト補助金 (1).xlsx` を実際に開き、選手強化費様式2-4のシート名（`様式２－４①②事業実施・実績報告書（選手強化費）`）からD11/U11を実測した。アプリ内`書類.xlsx`側は`様式２－４　事業実施・実績報告書（選手強化費）`（`xl/worksheets/sheet7.xml`、`drawing1.xml`と紐付け）。

### 1-2. 修正前の値（実測記録）

| | 原本(②) | アプリ内(修正前) |
|---|---|---|
| D11/U11 文字列 | `成年男子　　・　　成年女子` + `\n\n` + `少年男子　　・　　少年女子` | `成年男子　　・　　成年女子` + 全角空白8個 + `□` + 全角空白20個 + `少` + `年男子　　・　　少年女子`（改行なし1行） |
| 結合範囲 | D11:T13 / U11:AK13 | D11:T13 / U11:AK13（一致） |
| フォント | BIZ UD明朝 Medium, sz10 | BIZ UD明朝 Medium, sz10（一致） |

指示書記載の期待値`成年男子　　・　　成年女子\n\n少年男子　　・　　少年女子`と原本実測値が完全一致することを確認した。

### 1-3. ZIPエントリ・共有文字列の事前調査
- アプリ内`書類.xlsx`は全49エントリ。修正前に全エントリのSHA-256を記録した。
- D11/U11はいずれも`sharedStrings.xml`のインデックス270（`t="s"><v>270</v>`）を参照。全12シート・全worksheetXMLを走査し、**インデックス270を参照するのはD11・U11の2セルだけ**であることを確認（他セルへの影響なし。編集の安全性を確認済み）。
- インデックス270の実体は`<si>`要素で、4つの`<r>`(run)から構成されるリッチテキスト。run1（`□`+空白20個、`color theme="0"`＝背景色と同色で視覚上は不可視）が原本には存在しない余剰runであり、run0の末尾が原本の`\n\n`ではなく全角空白8個に置き換わっていた。run2(`少`)・run3(`年男子…少年女子`)は原本と完全一致しており無変更。

## 2. テンプレートの最小修正

### 2-1. D11/U11
`sharedStrings.xml`のインデックス270の`<si>`要素を、公式原本(②)の対応する共有文字列（`<si><r><t xml:space="preserve">成年男子　　・　　成年女子\n\n</t></r><r>...少</r><r>...年男子　　・　　少年女子</r><rPh…/></si>`、フォントは元から同一のため変更なし）へ**当該`<si>`要素だけ**を文字列レベルで置換した。ElementTreeでファイル全体をパース→再シリアライズする方式は使わず、正規表現で対象`<si>...</si>`の範囲だけを特定し、その部分文字列だけを差し替える方式を採った（他の292個の共有文字列・属性順・空白は一切触れない）。
- 結合範囲D11:T13/U11:AK13、フォント、罫線、塗り、配置、行高・列幅は変更していない（セル自体のstyle属性(`s="454"`/`s="456"`)は無変更）。
- `□`の一括置換は行っていない。全12シート・全セルを走査し、修正後に`□`を含むセルが0件であることを確認した。

### 2-2. drawing1の余剰楕円
`drawing1.xml`から、`from(col=38,row=6)`の2個（id=7,13）と`from(col=38,row=8)`の2個（id=2,8）、計4個の`<xdr:twoCellAnchor>`要素だけをXML要素単位で除去した。座標の再計算・置き直しは行っていない。選択丸12個、col37-39・row10-17の既存出力時削除対象8個（既存の`pruneStrayEllipses24`ロジックが引き続き担当）、他シートのdrawingには一切触れていない。

### 2-3. ファイル保持方法・対象外エントリのバイト一致
LibreOffice・Excel・openpyxl等でブック全体を開いて保存し直す方式は使わず、Pythonの`zipfile`で対象2エントリ（`xl/sharedStrings.xml`、`xl/drawings/drawing1.xml`）だけを差し替え、他の47エントリはZIPから読み出したバイト列をそのまま`zout.writestr()`で書き戻した。修正後、**全47個の対象外エントリが修正前のSHA-256と完全一致すること**をスクリプト内アサートで確認した（不一致が1件でもあれば例外で処理を止める設計）。

## 3. 自動テスト

`ExcelExportServiceTest.java`（既存、DB読み取り専用）に追加:

1. `form24Template_participantHeaderText_matchesOriginalNoBoxCharacter`（新規）: テンプレートのD11/U11が原本どおりの`\n\n`区切り文字列で`□`を含まないこと、結合範囲D11:T13/U11:AK13が維持されていることを直接検査。
2. `form24Template_strayEllipses_col38Row6And8AreAbsent`（新規）: テンプレートのdrawing1に`col=38,row=6`および`row=8`の楕円が0個であること、既存のprune対象(row10-17)の余剰8個は無変更で残っていることを直接検査。
3. `form24Template_allNameCategoryCombinations_selectExactlyOneEllipsePerSelectedSide`（既存）: `filterStray`の対象範囲を`row10-17`から**`row6-17`へ拡張**し、全16組合せで選択面2個・反対面0個・拡張後の印刷範囲外0個を再検証（全PASS）。

`ExcelExportServiceCycle41Test.java`（新規、`@Transactional`でDocker pilot DBへ実際に保存→出力→自動ロールバック。Cycle21SafetyAndTransactionTest・ExcelExportServiceCycle39Testと同じ隔離方針）:

4. `exportForm24_realGeneratedOutput_hasOriginalHeaderTextAndNoStrayEllipses`: `ProjectService.saveProject()`を実呼び出しして区分1(選手強化費)の活動を保存し、`ExcelExportService.exportForm24()`で実際に生成した出力ブック（テンプレート単体ではなく生成パイプラインを通した結果）のD11が原本どおりの文字列であること、col37-39・row6-9に余剰楕円が残っていないことを検査。テスト後にDBを直接確認し、保存したテストデータが1件も残っていないことを確認済み。

## 4. ビルド・実出力検証

1. `.\mvnw.cmd clean compile`はOneDriveの一時的なファイルロックで初回失敗したため、`target`を手動削除後に`.\mvnw.cmd -q -DskipTests compile`を実行し成功。`target/classes/書類.xlsx`をopenpyxlで直接開き、D11が原本どおりの文字列であることを確認した。
2. `mvnw.cmd test`をDocker pilotネットワーク内（`maven:3.9.16-eclipse-temurin-17`、db=pilot MySQL、ホストDB非接続）で全件実行し、**全件成功、失敗0・エラー0**（`MVN_EXIT_CODE=0`）。`ExcelExportServiceTest`単体（10件）、`ExcelExportServiceCycle41Test`単体（1件）も個別に非quietモードで実行し、全PASSを確認した。
3. Docker実出力検証(E2E): 既存データへの保存POSTは行わず（本番・既存Kazumaxデータは変更していない）、`ExcelExportServiceCycle41Test`の`@Transactional`による自動ロールバック機構でGET相当の出力検証（`exportForm24`実呼び出し）のみ実施。生成Excelでd11の`\n\n`保持・`□`なし・col37-39,row6-9の余剰楕円0個を構造検査し、全PASS。テスト後、`projects`テーブルに当該テストデータが残っていないことをSQLで直接確認した。
4. Docker volume、`.env`、バックアップ、配布ZIPには一切触れていない。

## 5. 版番号・commit

- `app.version`: `v1.06` → `v1.07`。`target/classes/application.properties`との一致を確認済み。
- 変更ファイル: `src/main/resources/書類.xlsx`（D11/U11・drawing1のみ）、`src/test/java/.../ExcelExportServiceTest.java`（新規2テスト+filterStray範囲拡張）、`src/test/java/.../ExcelExportServiceCycle41Test.java`（新規）、`src/main/resources/application.properties`、本報告書、`CURRENT_STATUS.md`。
- commit hash: （このコミットの直後に追記コミットで記載）

## 6. P4へ返す前の利用者確認項目（Kazumax向け・P2記載どおり）

P4 OK後、Kazumaxに選手強化費様式2-4を1件だけExcelで開いてもらい、次の2点だけ確認いただく想定:

1. 成年男女の行と少年男女の行が原本どおり2行で表示され、`□`がないこと。
2. 選んだ活動名・種別だけに丸があり、反対側・用紙外に不要な丸がないこと。

（本監査ではXML実測・自動テストで確認済みだが、目視環境が本セッションにないため実際の見え方の最終確認はKazumaxに委ねる。）
