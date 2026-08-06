# CURRENT STATUS

## 配布用ZIP 白リスト作成・展開検証完了、要相談1件（2026-08-06）

- **成果物**: プロジェクト直下 `アイスホッケー書類ツール_v1.0_配布用.zip`（約2.68MB、禁止ファイル0件、`.env`0件、正本チェックリストv1.3同梱）。
- **検証済み**: `.env`自動作成、Dockerビルド成功、失敗時にブラウザを開かず安全停止。
- **未検証・要相談**: このDocker Desktopに既存の`budget-pilot-db-data`ボリューム（過去サイクルの認証情報で初期化済み）があるため、新規`.env`との認証不一致でdbがunhealthyとなり、「真っさらな状態からの初回起動成功」は未確認。ボリューム削除の可否をDex(P4)判断待ち。
- **P3報告**: `docs/handoff/P3_CC_to_Dex/delivery_zip_distribution_preflight.md`
- **配布先PC 初回確認チェックリスト**: v1.3をP4承認済み（正本 `配布先PC_初回確認チェックリスト_v1.3_GoogleDocs取込用.docx`）。

## Current Cycle

- 配布用ZIP: P3完了。既存pilotボリュームの扱いについてDex(P4)判断待ち。

## 次の担当

- **Dex (P4)**: `docs/handoff/P3_CC_to_Dex/delivery_zip_distribution_preflight.md` を読み、既存`budget-pilot-db-data`ボリューム削除の可否、およびZIPのUTF-8ファイル名の実機Explorer展開確認を判断する。

## 今回読むべきファイル

1. `AGENTS.md`
2. `manuals/STARTUP_CHECKLIST.md`
3. `docs/PROJECT_RULES.md`
4. `docs/handoff/WORKFLOW_RULES.md`
5. `manuals/AI_TEAM_WORKFLOW.md`
6. `manuals/WORKFLOW_RULES.md`
7. `docs/handoff/P3_CC_to_Dex/delivery_zip_distribution_preflight.md`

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
