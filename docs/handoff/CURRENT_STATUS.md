# CURRENT STATUS

## Cycle 24 Take3待ち: CP932化後もbat実行経路で誤読しP4が再差し戻し（2026-08-06）

- **P4判定**: NG。CP932化後も対象PCの`cmd.exe`実行でbat本文が誤読され、開始処理を完遂できない。
- **差し戻し範囲**: まずASCII-only最小batで実行経路を確定する。日本語案内が必要なら、成功確認後に外部CP932メッセージファイルを`type`で表示する方式を最小追加で検証する。
- **P4記録**: `docs/handoff/P4_Rollback/cycle_24_smart_starter_and_ui_polish_take2.md`
- **確認済みOK**: `where docker.exe`分岐、印刷バッジAJAXの既存原子的Service経由、無効IDのHTTP 400、行内出力ⓘ0・ヘッダーⓘ1、`/export`・`/activity/export/year`のHTTP 200。
- **Docker状態**: P4検証後もapp/dbは停止。`budget-pilot-db-data` volume保持済み。ホストDBには未接続。

## Current Cycle

- Cycle 24 Take3: ASCII-only化で実行経路の誤読解消を確認。外部CP932メッセージも実行面は安全だが表示の目視確認のみ未達（P4待ち）

## 次の担当

- **Dex (P4 Take3)**: CC(P3 Take3)の報告 `docs/handoff/P3_CC_to_Dex/cycle_24_smart_starter_and_ui_polish_take3.md` を読み、対象PCで(1)開始・終了・volume保持の再確認、(2)`batch-messages-start.txt`/`batch-messages-stop.txt`の日本語バナーが正しく読めるかの目視確認、を行う。文字化けする場合は`type`呼び出し2行をコメントアウトすればASCII-only安全版に戻せる。

## 今回読むべきファイル

1. `AGENTS.md`
2. `manuals/STARTUP_CHECKLIST.md`
3. `docs/PROJECT_RULES.md`
4. `docs/handoff/WORKFLOW_RULES.md`
5. `manuals/AI_TEAM_WORKFLOW.md`
6. `manuals/WORKFLOW_RULES.md`
7. `docs/handoff/P3_CC_to_Dex/cycle_24_smart_starter_and_ui_polish_take3.md`

## Stop Conditions

- `git reset --hard` / `git restore .` / `git clean` の自動実行禁止
- `git add .` の自動実行禁止
- 作業中の他AI／ユーザー差分を勝手に変更・破棄しない
- 金額計算、Excel出力、DB構造、Mapperの業務ロジック変更禁止
- ホスト上の実本番データベース・データへの侵入・改ざん禁止
- 無関係な第三者や一般Webレジストリ(公開Docker Hub)へのコンテナ無謀大放流の禁止
- Docker CLI/Engine未確認のまま、Docker実機検証成功と報告しない
- ホストMySQLの認証情報を聞かない・入力しない・接続しない
- Docker `.env`へホストDBの値を入れない
- registry push・一般公開・第三者配布は禁止
- Git履歴書換え・force pushは別途明示承認なしに実行しない

## 履歴アーカイブ
- 古い進捗や過去サイクルの読み物一覧は `docs/handoff/STATUS_ARCHIVE.md` および各 handoff フォルダを参照
