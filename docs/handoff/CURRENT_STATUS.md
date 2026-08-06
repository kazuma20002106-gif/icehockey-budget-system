# CURRENT STATUS

## Cycle 25 完了: 最終UI仕上げをP4承認（2026-08-06）

- **P4判定**: OK。`a29e390`（app.version=v2.8.1）は表示/CSS/バージョン表記のみで、金額・Excel・DB・保存・AJAXへ無干渉。
- **実装**: ダッシュボードの決算書計上額ⓘ、360px `/export` の出力様式横はみ出し解消、新規入力ボタン主役化。
- **追加項目の扱い**: 新規入力ボタン主役化はAir発の追加UI提案。P4は既存URL・処理・保存への影響なしとして採用可能と判断。
- **P4記録**: `docs/handoff/P4_Dex_Review/cycle_25_final_ui_polish.md`

## Current Cycle

- Cycle 25 Take2: `/export`印刷バッジのトグル化・双方向同期を実装完了。既存`/activity/print-status`のみ再利用（P4待ち）

## 次の担当

- **Dex (P4 Take2)**: CC(P3 Take2)の報告 `docs/handoff/P3_CC_to_Dex/cycle_25_final_ui_polish_take2.md` を読み、`/export`↔`/activity`の双方向同期と差分範囲（`export/index.html`のみ）を確認する。

## 今回読むべきファイル

1. `AGENTS.md`
2. `manuals/STARTUP_CHECKLIST.md`
3. `docs/PROJECT_RULES.md`
4. `docs/handoff/WORKFLOW_RULES.md`
5. `manuals/AI_TEAM_WORKFLOW.md`
6. `manuals/WORKFLOW_RULES.md`
7. `docs/handoff/P3_CC_to_Dex/cycle_25_final_ui_polish_take2.md`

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
