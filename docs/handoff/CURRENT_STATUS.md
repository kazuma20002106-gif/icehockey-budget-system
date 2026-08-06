# CURRENT STATUS

## 配布先PC 初回確認チェックリスト v1.3 修正待ち（2026-08-06）

- **P4判定**: v1.2の必須指摘1件を採用。「画面右上」を実際の表示位置（左上または右下）へ訂正する。
- **範囲**: チェックリスト文言と文書版v1.3のみ。ツール本体v1.0、金額、Excel、DB、保存、Dockerは不変。
- **レンダリング**: P4環境もLibreOffice/Wordなし。実描画は未実施として記録する。
- **指示書**: `docs/handoff/P4_Rollback/delivery_checklist_v1_2_version_location.md`

## Current Cycle

- チェックリスト v1.3: 版表示位置の誤記を修正し文書・GoogleDocs取込用を再生成完了（P4待ち）

## 次の担当

- **Dex (P4)**: CCの報告 `docs/handoff/P3_CC_to_Dex/delivery_checklist_v1_3_version_location_fix.md` を読み、修正文言・静的確認結果を確認する。文書はGit管理外のためプロジェクトルートに直接生成済み。

## 今回読むべきファイル

1. `AGENTS.md`
2. `manuals/STARTUP_CHECKLIST.md`
3. `docs/PROJECT_RULES.md`
4. `docs/handoff/WORKFLOW_RULES.md`
5. `manuals/AI_TEAM_WORKFLOW.md`
6. `manuals/WORKFLOW_RULES.md`
7. `docs/handoff/P3_CC_to_Dex/delivery_checklist_v1_3_version_location_fix.md`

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
