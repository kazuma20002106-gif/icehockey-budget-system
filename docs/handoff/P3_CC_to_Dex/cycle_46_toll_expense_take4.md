# Cycle 46 Take4 P3報告 — NG-14〜17是正

受領通番27、対象差し戻し `docs/handoff/P4_Rollback/cycle_46_toll_expense_take3.md`（親コミット `03ea62b`）。
今回の指示（Kazumax経由）: 「未確定事項は推測せずNG-14〜17を是正・検証してDexへ返してください」。
NG-13（T1〜T6/T8の実生成2-2-1・2-2数式結果等）は、今回の指示範囲外として着手していない（詳細は「NG-13の状態」節）。

## NG-14: baseline照合は明示削除と送信欠落を区別しない → 是正

**設計変更**: baselineParticipantIds（フォームを開いた時点のID一覧）に加え、新しいhidden input
`deletedParticipantIds`（この保存で利用者が画面上で明示的に削除した既存参加者IDのカンマ区切り
一覧）を追加した。`removeRow()`は、削除対象の行が既存参加者（`participants[idx].id`>0）の場合に
限り、このhidden inputへIDを追記する（新規行の削除では何も追記しない）。

サーバー側（`ProjectService.saveProjectData`）は、既存活動（DBに参加者が1人以上いる）の保存で:

1. `baselineParticipantIdsCsv`が渡されない場合は、弱い検査へ後退させず即座に`StaleParticipantDataException`で安全停止する（missing基準は既存活動では常に拒否）。
2. baselineIdsが現在のDB参加者ID集合と一致しなければ拒否する（従来どおり、他操作による競合検出）。
3. `deletedParticipantIdsCsv`（nullは「削除申告なし」として空集合扱い）をbaselineIdsの部分集合として検証し、含まれないID（改ざん・不整合）があれば拒否する。
4. 送信された既存行のID集合と削除申告IDが重複していれば（同じIDが「残す」と「消す」の両方に現れる矛盾）拒否する。
5. 「送信された既存行」∪「削除申告」が baselineIds と完全に一致することを要求し、どちらにも現れないID（説明のつかない欠落）があれば拒否する。

`ActivityForm`に`deletedParticipantIds`フィールドを追加し、`ActivityController.save()`から
`ProjectService.saveProject(..., baselineParticipantIds, deletedParticipantIds)`（7引数版）へ渡す。
旧5引数版（レガシー・直接Service呼び出し向け）はbaseline/deletedIds双方null扱いで残すが、
既存活動に対しては上記1の安全停止が働くため、これまでのような「1件でも実在IDがあれば通す」弱い
検査には一切後退しない。新規活動（DBに参加者がまだいない）はこの強い検査自体の対象外。

**検証（`ProjectServiceNg11ParticipantSafetyTest`、使い捨てDBコンテナ・実DB、全7ケース成功）**:

| ケース | 結果 |
|---|---|
| baseline一致＋削除ID明示申告→1名削除 | 成功（残った1名が氏名で確認: 消したつもりのない方ではない） |
| baseline一致だが削除ID申告なしで1名欠落 | `StaleParticipantDataException`で拒否、DB2名とも残存 |
| 削除ID申告がbaselineに存在しないID（改ざん） | `StaleParticipantDataException`で拒否 |
| 削除ID申告と送信行IDが同一（矛盾） | `StaleParticipantDataException`で拒否 |
| baselineが古く欠落参加者を含まない | `StaleParticipantDataException`で拒否、DB2名とも残存（従来どおり） |
| baselineに実在しないIDが混入 | `StaleParticipantDataException`で拒否（従来どおり） |
| 既存活動でbaseline未送信（旧呼び出し） | `StaleParticipantDataException`で安全停止（Take3までの弱いフォールバックを撤廃） |

## NG-15: 確認と保存が原子的でなく、保存競合の対策が未完 → DB変更の要否はDexへ提示（未実装）

Dex指示どおり、DB変更を単独決定せず、CC単独では実装しない。以下の案を比較のため提示し、
P2承認を得てから実装する。

**問題の再確認**: `saveProjectData()`は「現在のDB参加者ID集合を読む」→「baseline/deletedIdsを検証する」
→「全削除→再作成する」という複数ステップから成るが、これら全体を1つのDBロックで保護していない。
2画面が同一活動をほぼ同時に開いて保存した場合、両方のトランザクションが「読む」時点では同じ
現在値を見て検証を通過し得るため、後からコミットした方が先にコミットした方の変更を検出できずに
上書きする可能性が残る（いわゆるlost update）。

**案A: 既存スキーマのまま、`projects`行への悲観ロック（`SELECT ... FOR UPDATE`）**
- 概要: `saveProjectData()`の冒頭で対象`projectId`の`projects`行を`FOR UPDATE`で読み、トランザクション終了までロックを保持する。同一活動への2つの保存トランザクションはこれで直列化され、後続のトランザクションは先行トランザクションのコミット後に初めて「現在のDB参加者ID集合」を読むため、baseline不一致を正しく検出できる。
- 対象経路: `saveProjectData()`冒頭のみ（マッパーXMLへ`FOR UPDATE`付きSELECTを1件追加）。
- 副作用: 同一活動への同時保存は、片方が「待たされてから失敗」になる（ブロックの後にbaseline不一致で拒否、ロールバック）。待ち時間が発生する以外の既存機能への影響はない想定。DDL変更は不要。
- 対象外: 異なる活動間の保存は従来どおり並行実行できる（`projectId`単位のロックのため）。

**案B: `projects`テーブルへの楽観ロック用`version`列追加（DBスキーマ変更）**
- 概要: `projects`に`version`列（整数、既定0）を追加し、`update`時に`WHERE id=? AND version=?`を条件にして更新件数0なら競合として拒否する。
- 対象経路: `projects`テーブルのDDL変更、`ProjectMapper.update()`の条件・更新件数チェック、既存DB移行（既存行へ`version=0`を設定する冪等DDL、ロールバック手順）。
- 副作用: スキーマ変更が伴うため、Dex事前監査（冪等DDL・旧DB移行・途中失敗時の復元）が必須。ブロックせず即座に競合を検出できる利点はあるが、変更範囲・リスクは案Aより大きい。

**CC所感（決定ではなく参考情報）**: 対象経路が狭く、DDL不要で副作用の見積もりがしやすい案Aを推奨するが、最終判断はDex(P2)の事前監査に委ねる。承認が得られるまで、いずれも実装しない。

**物理同時実行の実測検証**: 今回は上記の実装自体を保留したため、「2画面逐次・同期バリア付き2物理
トランザクション同時」の実測試験も未実施（実装のないロジックを検証できないため）。承認後の実装と
同じTakeで、この物理同時実行試験も合わせて実施する。

## NG-16: 交通費0・高速あり・宿泊ありは未確定判定を素通り → 是正

`ExcelExportService.preflightTollOnlyParticipants()`の判定条件を、`!hasAnyCost(part) && toll>0`
（交通費・宿泊費・個人雑費の合計が0円の場合のみ）から、`nz(transportCost)==0 && toll>0`
（宿泊費・個人雑費の値を一切問わない）へ変更した。これにより「燃料代0円・有料道路代1,000円・
宿泊費5,000円」のような、従来は`hasAnyCost()==true`で判定対象外だったケースも正しく検出し、
様式2-6を含む出力全体を安全停止する。

**検証（`ExcelExportServiceNg9TollOnlyParticipantTest`、実DB）**: 新規ケース
`preflightTollOnlyParticipants_detectsEvenWhenAccommodationCostIsPositive`（宿泊費5,000円・
交通費0円・有料道路代700円）で`TollOnlyParticipantException`が発生することを確認。既存の
全5ケース（宿泊0円の高速代のみ検出・2-6/全帳票の出力バイト0・2-5/2-4は対象外・通常参加者は
誤検出なし）も引き続き成功。

## NG-17: 未確認のunknown transport method、画面とエラー案内の穴 → 是正

1. `Expense.isLegacyUnconfirmedToll()`を、「`transportMethod`が『自家用車』でない場合は常にfalse」
   というブラックリスト方式から、「`transportMethod`が既知の公共交通手段（航空機・バス・電車、
   構造的に有料道路代が混入し得ない）のいずれかである場合だけfalse」というホワイトリスト方式へ
   変更した。これにより、`transportMethod`がnull・空文字・未知の値（データ不整合、将来の選択肢
   追加漏れ等）の行も、自家用車と同様に未確認判定の対象に含まれる（以前は無条件に「公共交通」と
   推定され見逃されていた）。
2. `export/year_setup.html`に、`activity/list.html`・`export/index.html`と同内容の
   `toll_only_participant`案内バナーを追加した。
3. 読み取り専用の集計経路（活動一覧・ダッシュボード・出力プレビュー・ダウンロード等、多数の
   呼び出し元を持つ`Expense.aggregate()`）から伝播する`ExpenseAmountOverflowException`
   （NG-10是正）が、以前はどのControllerでも捕捉されず素のサーバーエラー画面になっていたため、
   `GlobalControllerAdvice`へ`@ExceptionHandler`を追加し、`/activity?error=amount_overflow`へ
   一括リダイレクトするようにした。`activity/list.html`に対応する案内バナーを追加した
   （読み取り専用の例外であり、DB書き込みは発生していないことを明記）。

**検証（`ExpenseTollCalculationTest`、DB不要の純粋ロジック）**: 新規3ケース
（`transportMethod=null`→true、未知の文字列→true、既知の公共交通3種→いずれもfalse）が成功。
既存の「バス」を使ったテストも引き続き成功（ホワイトリストに含まれるため変化なし）。

## NG-13の状態（今回は未着手）

今回のKazumax指示は「NG-14〜17を是正・検証」に限定されていたため、T1〜T6/T8（実生成の2-2-1・
2-2数式結果、全入口の実HTTP検証、旧バックアップの新版復元・部分移行・旧版復帰）には着手していない。
Take3時点から状態は変わっていない（未実施のまま継続）。これを本当に今回のTakeへ含めるべきかは
Dexの判断を仰ぎたい。含める場合は別途スコープ・時間の確認をお願いしたい。

## 保留（Take3から継続、未変更）

- 燃料代0円で高速代のみの人を2-6に0円で記載するか否か、通常出力一式に様式2-7を含めるか否かは、
  引き続きKazumaxの判断待ち（推測で実装していない）。

## 検証環境・対象コミット

- 対象: 本Take4のコード変更（親コミット `03ea62b`）。
- 使い捨てコンテナ: `cc-test-db-cycle46-take4`（`mysql:8.0`、検証後`docker rm -f`で削除予定。
  本番コンテナ`budget-system-db-1`/`budget-system-app-1`には一切触れていない）。
- `mvn test`: 全217件成功（Take3の210件＋今回追加7件）。Failures:0 Errors:0。
- `app.version=v1.15`。
- Dexの独立実行試験なし。ZIP作成・配布なし。
