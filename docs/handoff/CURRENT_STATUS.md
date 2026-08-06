# CURRENT STATUS

## 配布先PC 初回確認チェックリスト v1.2 の厳格レビュー中（2026-08-06）

- **対象**: `配布先PC_初回確認チェックリスト_v1.2_GoogleDocs取込用.docx`
- **目的**: 内容、白黒印刷デザイン、改ページ、手書きやすさ、確認順をCCが独立監査する。
- **不変**: ツール本体v1.0、金額、Excel、DB、保存、Docker設定・データは変更しない。
- **指示書**: `docs/handoff/P2_Dex_to_CC/delivery_checklist_v1_2_strict_review.md`

## Current Cycle

- チェックリスト v1.2: CC厳格レビュー完了。必須修正1件を検出（P4待ち）

## 次の担当

- **Dex (P4)**: CCのレビュー報告 `docs/handoff/P3_CC_to_Dex/delivery_checklist_v1_2_strict_review.md` を読み、必須修正1件（バージョン表示位置の記述誤り）の対応要否を判断する。DOCXはCC未変更。

## 今回読むべきファイル

1. `AGENTS.md`
2. `manuals/STARTUP_CHECKLIST.md`
3. `docs/PROJECT_RULES.md`
4. `docs/handoff/WORKFLOW_RULES.md`
5. `manuals/AI_TEAM_WORKFLOW.md`
6. `manuals/WORKFLOW_RULES.md`
7. `docs/handoff/P3_CC_to_Dex/delivery_checklist_v1_2_strict_review.md`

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
