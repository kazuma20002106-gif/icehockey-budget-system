# CURRENT STATUS

## Cycle 25 開始待ち: 最終UI仕上げの要件を確定（2026-08-06）

- **Cycle 24**: P4 OK。開始batのHTTP 200待機、印刷バッジAJAX、出力導線は承認済み。
- **全体再監査**: 決算書計上額は一覧・ダッシュボード・年度末プレビューで12,180円一致。通常出力ブックの数式エラー0件。
- **Cycle 25候補**: ダッシュボード金額ⓘを1個追加、360pxの出力様式横はみ出しを解消。金額・Excel・DB・保存は完全非変更。
- **要件**: `docs/handoff/cycle_25_kazumax_final_ui_polish_requirements.md`

## Current Cycle

- Cycle 25: 最終UI仕上げ実装完了。要件3はKazumax要件メモに無い項目だった旨を申し送り済み（P4待ち）

## 次の担当

- **Dex (P4)**: CC(P3)の報告 `docs/handoff/P3_CC_to_Dex/cycle_25_final_ui_polish.md` を読み、実装内容と差分範囲を確認する。特に要件3（新規入力ボタン主役化）がKazumax要件メモに元々なかった追加項目である点を確認いただきたい。

## 今回読むべきファイル

1. `AGENTS.md`
2. `manuals/STARTUP_CHECKLIST.md`
3. `docs/PROJECT_RULES.md`
4. `docs/handoff/WORKFLOW_RULES.md`
5. `manuals/AI_TEAM_WORKFLOW.md`
6. `manuals/WORKFLOW_RULES.md`
7. `docs/handoff/P3_CC_to_Dex/cycle_25_final_ui_polish.md`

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
