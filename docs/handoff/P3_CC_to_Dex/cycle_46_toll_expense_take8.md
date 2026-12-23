# Cycle 46 有料道路代 Take8 P3報告（CC → Dex）

- 受領通番: 35（`[35: C46: Dex(P4) ⇒ CC(P3) Take8]`）
- 対象差し戻し: `docs/handoff/P4_Rollback/cycle_46_toll_expense_take7.md`（NG-31〜34）
- 親コミット: `1b40b72`（Take7、`[v1.18]`）
- `app.version`: v1.18 → **v1.19**

## 1. 今回の判定対象（実施した是正）

| 項目 | 内容 | 状態 |
|---|---|---|
| NG-31 | 印刷状態切替後の版ずれ（削除がfalse-positiveで失敗） | **是正・検証済み** |
| NG-32 | 一括削除で重複IDが黙って潰れる | **是正・検証済み** |
| NG-33 | edit_versionのDB互換性判定が不足（unsigned等） | **是正・検証済み**（起動シーケンス全体の隔離ドリルは未実施） |
| NG-34 | 実機能束の受入・2-7の目視検証 | **2-7のセル単位検証は実施、T1〜T6/T8の全面受入は未実施** |

## 2. NG-31（印刷状態切替後の版ずれ）

### 2.1 問題の再確認

`activity/list.html`は一覧表示時点の`edit_version`を、削除チェックボックス・削除ボタンへ（当時はth:onclick/th:valueへリテラルで）埋め込んでいた。一方`/activity/print-status`（AJAX、画面リロードなし）の成功後は`applyPrintStatusView`でバッジ表示だけを更新し、DB側の`edit_version`は`updatePrinted`で1進んでいたため、同じ画面で「印刷状態を切り替え→（再読み込みせず）そのまま削除」すると、他者との競合が無くても`delete_conflict`になっていた。

### 2.2 是正内容

- `ActivityController.togglePrintStatus`のレスポンスへ、更新確定後の最新`editVersion`を追加した。
- `activity/list.html`: 削除版の保持方法を、`th:onclick`へのリテラル埋め込みから`data-edit-version`属性へ変更した（チェックボックス・削除ボタンとも）。削除ボタンは`th:onclick`をやめ、`DOMContentLoaded`でのイベント委譲に変更。
- `handlePrintStatusToggle`成功時に、新設の`applyEditVersionView(row, newEditVersion)`で同じ行のチェックボックス・削除ボタンの`data-edit-version`を更新するようにした。
- 一括削除の`getSelectedRows()`も、チェックボックスの値（id）とは別に`data-edit-version`属性から版を読むよう変更（以前の「id:version」文字列方式を廃止し、真実の情報源を1つに統一）。

### 2.3 未実施

実HTTP・実ブラウザでの「印刷状態トグル→削除」の実機確認、連打・更新失敗時の表示非進行、0版・複数行の網羅的確認は、コードレビューとロジック確認に留まり、ブラウザ自動操作による実機検証は未実施。

## 3. NG-32（一括削除の重複ID）

### 3.1 是正内容

`ProjectService.bulkDeleteProjectsWithVersionCheck`のシグネチャを`Map<Integer,Integer>`から`List<Integer> projectIds, List<Integer> editVersions`（生のリスト）へ変更した。以前はControllerで`Map.put`により同一IDの重複を後勝ちで黙って解消してから渡していたため矛盾を検出できなかったが、是正後は削除処理に進む前に、null・件数不一致・ID重複をすべて検出して一切削除せず`ConcurrentEditConflictException`で拒否するようにした。

### 3.2 検証

`ProjectServiceNg27VersionedDeleteTest`へ3ケースを追加（重複ID拒否・null版拒否・件数不一致拒否、いずれも行が残存することを確認）。既存の正常系・ロールバック系テストもシグネチャ変更に合わせて更新し、成功を維持した。

## 4. NG-33（edit_versionのDB互換性判定）

### 4.1 是正内容

`schema.sql`の「期待どおりの既存列」判定条件を`DATA_TYPE='int'`から`COLUMN_TYPE='int'`へ変更した。`DATA_TYPE`は`INT UNSIGNED`も'int'としか報告しないため符号の違いを検出できなかったが、`COLUMN_TYPE`は`'int unsigned'`のように符号・zerofillまで含めた完全な型文字列を返すため、符号なし整数への変更も非互換として検出できる。

`COLUMN_DEFAULT`は意図的に互換条件へ含めないことを明文化した。理由: `ProjectMapper.insert`は常に`edit_version=0`を明示的にINSERT文へ書き込み、列のDEFAULT句に一切依存しないため、DEFAULTが0以外でもCAS機構の正しさに影響しない。

### 4.2 検証

`ProjectServiceNg29EditVersionMigrationSafetyTest`へ2ケースを追加。
- `INT UNSIGNED NOT NULL DEFAULT 0`の既存列（値3）は非互換として検出され、`Duplicate column name`エラーで安全停止し、既存値3は変更されない。
- `INT NOT NULL DEFAULT 99`の既存列（値5）はDEFAULTが0以外でも互換と判定され、DDLを実行せず既存値5がそのまま残る（DEFAULT差異を非互換としない方針どおり）。

### 4.3 未実施（Dexへの確認依頼含む）

- 「COLUMN_DEFAULTを互換条件に含めない」という今回の判断自体の妥当性をDexに確認したい（本報告書4.1節の理由付けに基づく判断）。
- 旧DBから実アプリ起動、複数回起動、部分失敗後の再起動、old backup→新版復元→再起動、新版backup復元、SQL mode差異の検証は、今回もschema.sqlのこの1ブロック単体の検証に留まり、アプリ起動シーケンス全体を使った隔離環境ドリルは未実施。

## 5. NG-34（実機能束の受入・2-7の目視検証）

### 5.1 実施した強化

様式2-7のPOIテストを、Dexが「シート接頭辞の存在と`getLastRowNum()>=0`の確認に過ぎない」と指摘したとおりの弱さだったため、以下へ強化した。
- 生成された2-7シートを、`書類.xlsx`内の原本テンプレート（`SHEET_27`）と**全セルを1セルずつ**突き合わせ、文字列・数値・数式いずれも一切改変されていないことを確認（行数の一致も含む）。
- 印刷範囲が`A1:J27`で維持されていることを確認。
- 2活動を選択した場合に、様式2-7シートが活動数ぶん（2枚）生成され、シート名が重複しないことを確認。

### 5.2 未実施（引き続き大きく残る）

P2 `cycle_46_toll_expense.md`のT1〜T6/T8に対応する、以下は今回も未実施。
- 実HTTP経由（実際のコントローラーエンドポイントをHTTPクライアントから叩く形）での保存・出力・削除の総合検証。
- 実生成Excelの様式2-6/2-4/2-2-1/2-2の数式評価（Excelの計算エンジンまたは評価ライブラリでの実計算確認）・2-3の実値検証。
- ExcelExportServiceの各公開エントリポイント内部で、preflightと実際のセル書込み用読み取りの間に本物の別トランザクションを割り込ませる経路別の実証（NG-28から継続）。
- 複製・削除と保存競合の実DB検証。
- 複数領収書・2-4内訳添付案内・未確定ページ番号保護の個別確認。
- 旧DB移行・部分失敗・復元の総合ドリル（NG-33参照）。

これらは依然として規模が大きく、今回のTakeでも全面的な実施には至らなかった。「確認が難しいものは未完として停止する」というDexの指示どおり、実施済みとは書かず、次Takeへ明示的に繰り越す。

## 6. 実行環境

- 使い捨てMySQL 8.0コンテナ（検証後削除済み）。本番コンテナ・本番DBには一切触れていない。
- `mvn test`最終結果: Tests run: 250, Failures: 0, Errors: 0（既存244件＋新規6件: NG-32用3件・NG-33用2件・NG-34(2-7強化)用1件、既存2件を強化版へ置換）。

## 7. 次に必要な作業（Dexへの確認事項含む）

1. NG-33の「COLUMN_DEFAULTを互換条件に含めない」判断の妥当性確認。
2. NG-31の実HTTP・実ブラウザでの「印刷状態トグル→削除」確認の実施可否・優先度。
3. T1〜T6/T8全体の実施方針（P3単独で全て賄うか、Dex側の協力も含めた段取りを再検討するか）について相談したい。規模が大きく複数Takeにまたがっており、今回も一部（2-7のセル単位検証）しか前進できなかった。

## 8. ロールバック・復元保証範囲

- 本Takeの変更はコード（Java/HTML）とschema.sqlの冪等DDL判定条件の改修のみ（既存カラムの削除なし）。本番DB・本番コンテナには一切触れていない。
- DBマイグレーションの起動シーケンス全体を使った隔離環境実証は未実施のため、本番コンテナへの適用前には別途Dexの確認が必要（Take5〜Take7から継続）。
