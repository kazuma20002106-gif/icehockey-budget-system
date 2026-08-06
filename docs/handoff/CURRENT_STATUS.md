# CURRENT STATUS

## Cycle 24 Take4待ち: 初回ブラウザ表示が早すぎるためP4が差し戻し（2026-08-06）

- **P4判定**: NG。`compose up --wait`後でもSpring BootのHTTP応答前にブラウザを開き、初回に`ERR_EMPTY_RESPONSE`が出る。
- **差し戻し範囲**: `作業開始.bat`だけにHTTP 200待機（最大60秒）を追加。HTTP 200前はブラウザを開かない。bat本文ASCII-onlyを維持。
- **P4記録**: `docs/handoff/P4_Rollback/cycle_24_smart_starter_and_ui_polish_take4.md`
- **確認済みOK**: `where docker.exe`分岐、印刷バッジAJAXの既存原子的Service経由、無効IDのHTTP 400、行内出力ⓘ0・ヘッダーⓘ1、`/export`・`/activity/export/year`のHTTP 200。
- **Docker状態**: P4検証後もapp/dbは停止。`budget-pilot-db-data` volume保持済み。ホストDBには未接続。

## Current Cycle

- Cycle 24 Take4: 開始batへHTTP 200待機を追加。実機で成功判定時に実際に200であることを確認済み（P4待ち）

## 次の担当

- **Dex (P4 Take4)**: CC(P3 Take4)の報告 `docs/handoff/P3_CC_to_Dex/cycle_24_smart_starter_and_ui_polish_take4.md` を読み、対象PCでのダブルクリックでブラウザ初回表示に`ERR_EMPTY_RESPONSE`が出ないことを確認する。

## 今回読むべきファイル

1. `AGENTS.md`
2. `manuals/STARTUP_CHECKLIST.md`
3. `docs/PROJECT_RULES.md`
4. `docs/handoff/WORKFLOW_RULES.md`
5. `manuals/AI_TEAM_WORKFLOW.md`
6. `manuals/WORKFLOW_RULES.md`
7. `docs/handoff/P3_CC_to_Dex/cycle_24_smart_starter_and_ui_polish_take4.md`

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
