# Cycle 25 P3 Take2 実装報告：/export 印刷バッジのトグル化・双方向同期

[C1: CC(P3) ⇒ Dex(P4) Take2]

前回P4 OK（`a29e390`）済みの要件1〜3・バージョンには手を加えていない。今回はAirのBlueprint更新で追加された要件4（`/export`側の印刷バッジをトグル化し、`/activity`側と双方向同期させる）のみを実装した。

## 0. 前提確認

- 要件1〜3（ダッシュボードⓘ、360px対応、ボタン視覚階層）は既に`docs/handoff/P4_Dex_Review/cycle_25_final_ui_polish.md`でP4 OK済みのため再実装していない。
- `app.version`は前回commitで既に`v2.8.1`済みのため、今回は**バージョン変更なし**（テンプレートのみの追加変更だが、Blueprintの版数指定`v2.8.1`は既に満たされているため据え置き）。

## 1. 変更ファイル

- `src/main/resources/templates/export/index.html`のみ。

### 未変更確認（禁止領域・既存導線）

- `ActivityController.java`（既存の`POST /activity/print-status`をそのまま再利用。新規エンドポイント・新規SQLは追加していない）
- `ProjectService.java` / `ProjectMapper.java` / `ProjectMapper.xml`：無変更
- `schema.sql`、Excel帳票関連：無変更
- `/export`の出力フォーム（`exportForm`）のPOST先・hidden検索条件6項目・Excel生成ロジック：無変更
- `activity/list.html`：無変更（Cycle 24実装のまま）

## 2. 実装内容

`export/index.html`の事業一覧テーブル内、`<span class="badge">未印刷/印刷済</span>`（表示専用）を、`activity/list.html`と同一パターンの`<button class="badge rounded-pill border-0 print-status-toggle-btn" ...>`へ置き換えた。あわせて、同ファイル内`<script>`へ`list.html`と同一ロジックの`applyPrintStatusView`/`handlePrintStatusToggle`関数と`DOMContentLoaded`でのイベント登録を追加した。

- 通信先は既存の`POST /activity/print-status`（Cycle 24実装、`ProjectService#updatePrintedStatusAtomic`を1件IDで呼ぶ既存の安全なエンドポイント）をそのまま再利用。新規Controller/Service/Mapperの追加・変更は一切ない。
- 成功レスポンスを受け取るまで色・文言・`data-is-printed`・`aria-pressed`を変えない非楽観的更新。通信中はbuttonを`disabled`にし二重クリックを防止。失敗時はSweetAlert2でエラー通知し表示は変更しない（`list.html`と同一仕様）。

## 3. 双方向同期の実機検証（Docker pilot、検証専用データ）

検証専用活動（会場名`C25_SYNC_TEST_検証専用会場`、id=39、成年男子、ホストDB・実データ非使用）を作成し、以下を実測した。

| 手順 | 結果 |
|---|---|
| ①`/activity`でid=39が「未印刷」であることを確認 | 一致 |
| ②`/export?printedStatus=all`を開き、同じid=39が同じく「未印刷」であることを確認 | 一致（往路：初期状態の一致） |
| ③`/activity`側でid=39をクリックし「印刷済」に切替 | `/activity`側で即座に「印刷済」表示に変化 |
| ④`/export`を開き直し、id=39の状態を確認 | **「印刷済」に反映済み**（`/activity`→`/export`の同期を確認） |
| ⑤`/export`側でid=39をクリックし「未印刷」へ戻す | `/export`側で即座に「未印刷」表示に変化 |
| ⑥`/activity`を開き直し、id=39の状態を確認 | **「未印刷」に反映済み**（`/export`→`/activity`の同期を確認） |

双方向とも、DB（`is_printed`）を唯一の情報源として即時反映されることを確認した。検証後、id=39は`POST /activity/39/delete`で削除済み（ホストDB・実データには一切触れていない）。

## 4. レスポンシブ確認（要件2の回帰確認）

バッジをbutton化した後も、360px幅で`document.documentElement.scrollWidth === window.innerWidth`（横スクロールなし）を再確認した。1280px幅でも出力様式selectの表示幅331pxを維持し、既存のコンパクトな横並びに変化がないことを確認した。

## 5. ビルド・到達確認

- `.\mvnw.cmd -q -DskipTests compile` 成功。
- Docker pilot再ビルド後、`/activity`・`/export`ともHTTP 200。

## 6. クリーン証明（`git diff --name-only`）

```
src/main/resources/templates/export/index.html
```

上記1ファイルのみ。Controller/Service/Mapper/schema/Excelテンプレート/Docker設定/他AI・ユーザーの既存差分への変更はゼロ。

## 7. commit / バージョン

- `app.version=v2.8.1`（変更なし。前回commitで既に適用済みのため）
- commit hash: `<COMMIT_HASH_PLACEHOLDER>`

## 8. Dexへの申し送り事項

1. `/export`の新規トグルボタンが、既存の`/activity/print-status`エンドポイントのみを呼び、新規Controller/Service/Mapperを追加していないことをご確認いただきたい。
2. 双方向同期はCC側のDocker pilot実機で実測済み（3節）。可能であれば対象PCでも同様の往復テストの再現をお願いしたい。
