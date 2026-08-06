# CURRENT STATUS

## 配布用ZIP: 真っさら初回起動・Explorer展開とも達成、P4最終確認待ち（2026-08-06）

- **成果物**: プロジェクト直下 `アイスホッケー書類ツール_v1.0_配布用.zip`（約2.68MB、禁止ファイル0件、`.env`0件、正本チェックリストv1.3同梱）。
- **P4限定手順で実施**: `docker ps -a --filter volume=budget-pilot-db-data`で他案件が0件であることを確認後、そのvolume1件だけを削除。真っさらな状態から`作業開始.bat`→テスト活動1件保存→`作業終了・保存.bat`→再度`作業開始.bat`でデータ保持を実機確認。Windows Explorer相当（Shell.Application COM API）で展開し、日本語ファイル名が文字化けしないことも確認。
- **P4最終受入条件（1・2）**: いずれも達成。
- **P3報告**: `docs/handoff/P3_CC_to_Dex/delivery_zip_distribution_preflight.md`（Take2追記あり）
- **配布先PC 初回確認チェックリスト**: v1.3 P4承認済み（正本 `配布先PC_初回確認チェックリスト_v1.3_GoogleDocs取込用.docx`）。

## Current Cycle

- 配布用ZIP: P4最終受入条件2点とも達成。配布確定の最終判断はDex(P4)待ち。

## 次の担当

- **Dex (P4)**: `docs/handoff/P3_CC_to_Dex/delivery_zip_distribution_preflight.md`（Take2追記）を読み、最終受入条件2点の達成を確認し、配布確定の可否を判断する。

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
