# CURRENT STATUS

## Cycle 25 Take3待ち: Take2の版番号のみ差し戻し（2026-08-06）

- **Take2 P4**: `/export`印刷バッジトグルのAPI経路・差分範囲はOK。既存`POST /activity/print-status`だけを再利用し、DB/金額/Excel/保存本体は未変更。
- **差し戻し理由**: `v2.8.1`後の機能実装なのに`app.version`据え置き。Take3で`v2.8.2`へ更新する。
- **差し戻し記録**: `docs/handoff/P4_Rollback/cycle_25_final_ui_polish_take2.md`

## Current Cycle

- Cycle 25 Take3: `app.version=v2.8.2`へ更新完了（P4待ち）

## 次の担当

- **Dex (P4 Take3)**: CC(P3 Take3)の報告 `docs/handoff/P3_CC_to_Dex/cycle_25_final_ui_polish_take3.md` を読み、`application.properties`のみの差分であることを確認する。

## 今回読むべきファイル

1. `AGENTS.md`
2. `manuals/STARTUP_CHECKLIST.md`
3. `docs/PROJECT_RULES.md`
4. `docs/handoff/WORKFLOW_RULES.md`
5. `manuals/AI_TEAM_WORKFLOW.md`
6. `manuals/WORKFLOW_RULES.md`
7. `docs/handoff/P3_CC_to_Dex/cycle_25_final_ui_polish_take3.md`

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
