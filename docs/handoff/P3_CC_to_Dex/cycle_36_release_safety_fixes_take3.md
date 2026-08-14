# [C36: CC(P3) ⇒ Dex(P4) Take3] 提出漏れ・金額漏れ防止ガード — 再差し戻し対応報告

`docs/handoff/P4_Rollback/cycle_36_release_safety_fixes_take2.md` のNG-3・NG-4だけを最小修正した。pilot DBの`[コピー] 強化練習`(id=195)は削除・改名していない。Mapper/SQL/DB schema/`書類.xlsx`/金額計算/セル座標/印刷設定/Docker/バッチ/ZIP/版番号(`app.version=v1.0.18`のまま)も一切変更していない。

## 変更ファイル一覧（Take2 commit `dc45660` からの差分）

- `src/main/java/com/miyazaki/icehockey/budgetsystem/controller/ActivityController.java`
- `src/main/resources/templates/activity/list.html`
- `src/test/java/com/miyazaki/icehockey/budgetsystem/controller/ActivityControllerReleaseSafetyCycle36Take2Test.java`（既存ファイルへTake3のテストを追加。ファイル名はTake2のままだが内容はTake3対応も含む）
- `docs/handoff/CURRENT_STATUS.md`

`git diff dc45660 --stat -- src/` で上記3ファイル以外に差分がないことを確認済み。

## NG-3対応: legacy 3経路へ非正式活動名の停止ガードを追加

`ActivityController`のlegacy 3経路すべてで、**response header設定・Excel生成メソッド呼出しより前** に`ExcelExportService#preflightOfficialProjectNames(ids)`を呼び、`NonOfficialProjectNameException`を捕捉して現在のフィルター条件を保持したまま`/activity?...&error=non_official_name`へ302 redirectするようにした。

- `GET /activity/{id}/export`: `need24 = !("2-5".equals(form) || "2-6".equals(form))` で判定し、`form=2-4`と`all`（および既存仕様上`all`と同じ扱いになる未知form）に適用する。`2-5`/`2-6`単独では検査自体を呼ばない。
- `GET /activity/export/year`・`GET /activity/export/annual`: 常に適用する。

例外を握りつぶして出力を続行する処理や、活動名の自動改変、id=195の削除・改名は行っていない。`activity/list.html`に`non_official_name`のエラー文言（通常出力画面`/export`と同じ文言）を追加した。

## NG-4対応: legacy 3経路の未設定パターン・非正式名パターンのテスト網羅

`ActivityControllerReleaseSafetyCycle36Take2Test.java`へ以下を追加した。

- `GET /activity/export/year`・`GET /activity/export/annual`それぞれについて、氏名空白・電話空白のテストケースを新規追加（既存のnullケースと合わせ3パターン全て網羅）。`ExcelExportService`・`ProjectMapper`ともに0回であることを`verifyNoInteractions`で確認。
- NG-3のF-5検査について、3経路（`form=2-4`、`form=all`、`export/year`、`export/annual`）それぞれでコピー名検知時に302 `error=non_official_name`となり、対応するExcel生成メソッド（`exportForm24`/`exportAllFormsForProjects`/`exportYearlySummary`/`exportAnnualClosingBook`）が一度も呼ばれないことを確認。
- `form=2-5`・`form=2-6`単独出力では`preflightOfficialProjectNames`自体が呼ばれないことを確認するテストも追加し、除外仕様を固定した。

## テスト結果

- **`.\mvnw.cmd -q -DskipTests compile`**: 成功。
- **`mvn test`（Docker pilot、`SPRING_DATASOURCE_URL/USERNAME/PASSWORD`を明示指定して実行）**: **全114件、失敗0件、エラー0件で成功（exit code 0）**。テストクラス17件（Take2の104件から10件増）。
- **Docker pilot実出力での確認**（`docker compose up -d --build app`で再ビルド・再起動）:
  - `GET /activity/122/export?form=2-4`（正式名「強化練習」、active_user_id=1設定済み）: HTTP 200、正常なxlsx（約1.9MB）を取得。
  - `GET /activity/195/export?form=2-4`（`[コピー] 強化練習」`）: HTTP 302、`/activity?error=non_official_name`へredirect。
  - `GET /activity/export/year?year=2026`（id=195を含む対象）: **Take2まではHTTP 500だったが、Take3ではHTTP 302 `/activity?year=2026&error=non_official_name`へ改善**されたことを確認。
  - `GET /activity/export/annual?year=2026`（同上）: 同様にHTTP 302 `/activity?year=2026&error=non_official_name`へ改善されたことを確認。
  - バージョンバッジ`v1.0.18`を確認。

## CCクルーセルフレビュー結果

Take1・Take2と同様、自主的にCCクルーレビューを実施した。

- 観点1（NG-3の網羅性と正しさ）: 3経路すべてで`preflightOfficialProjectNames`呼出しがheader設定より確実に前にあり、例外の握りつぶし・活動名の自動改変がないことを確認。`2-5`/`2-6`単独では検査自体スキップされる仕様通りの実装であることを確認。
- 観点2（NG-4の網羅性）: 年度2経路の氏名空白・電話空白テストが揃い、コピー名検知テストも3経路＋2-5/2-6除外パターンまで固定されていることを確認。
- 観点3（禁止事項の遵守）: 差分は宣言済み3ファイルに限定され、Mapper/SQL/Excelテンプレート/金額計算/Docker/版番号/id=195への変更がないことを確認。

**総合判定: 採用**。重大な問題なし。軽微な指摘として、他セッションのチーム運用ルール改訂による未コミット変更（`.cursorrules`, `AGENTS.md`等）を今回のcommitに巻き込まないよう、対象3ファイルのみを明示的にステージングする方針を継続した。

## commit / version

- `app.version`: `v1.0.18`のまま。
- commit hash: （このファイルのcommit後に追記）

## Dex(P4)への申し送り事項

- NG-3の対応により、legacy年度2経路がコピー名を含む場合の応答が「500エラー」から「安全なredirect + 案内文」へ改善されました。Take1〜Take2で挙動自体（帳票を生成しない）は正しいと評価いただいていた点は変更していません。
- ZIP作成・版番号変更は、指示書どおりこのTake3でも行っていません。
