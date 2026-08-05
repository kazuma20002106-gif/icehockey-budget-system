# CURRENT STATUS

## Cycle 23 完了: Dockerローカル試運転・本人お披露目を許可（2026-08-06）

- **P4判定**: OK。`app.version=v2.7.1`。Docker Engine再起動後も、専用DB・非root・3306非公開・schema・volume・主要HTTP・ログ・禁止領域DIFFをDexが実機再確認。
- **Kazumax決定**: ホストDBの旧パスワードを聞かない・入力しない・変更しない。ローテーションはCycle 23の停止条件ではない。
- **本人お披露目**: 指定本人への直接お披露目を許可。registry push・一般公開・第三者配布は引き続き禁止。
- **手渡し範囲**: `.env`、`.git`、`docs/handoff`、ログ、`target`、一時ファイルを含めない。受取人が`.env.example`からpilot専用`.env`を作る。
- **P4記録**: `docs/handoff/P4_Dex_Review/cycle_23_docker_pilot_environment_take2.md`
- **将来保留**: Git履歴の旧ホストDB認証情報は外部共有・公開前に別危険タスクで判断する。`docs/proposals/Dex_cycle_23_credential_history_followup.md`

## Current Cycle

- Cycle 24: スマート全自動バッチ（作業開始/作業終了・保存）＆ UIツールチップ極上洗練化・ワンタッチトグルバッジ開通（P3完了・P4待ち）

## 次の担当

- **Dex (P4)**: CC(P3)の実装報告 `docs/handoff/P3_CC_to_Dex/cycle_24_smart_starter_and_ui_polish.md` を読み、事後レビューを行う。バッチのダブルクリック実機確認は本セッションのツール制約により未達（報告書2.3参照）。

## 今回読むべきファイル

1. `AGENTS.md`
2. `manuals/STARTUP_CHECKLIST.md`
3. `docs/PROJECT_RULES.md`
4. `docs/handoff/WORKFLOW_RULES.md`
5. `manuals/AI_TEAM_WORKFLOW.md`
6. `manuals/WORKFLOW_RULES.md`
7. `docs/handoff/P2_Dex_to_CC/cycle_24_smart_starter_and_ui_polish_instructions.md`
8. `docs/handoff/P3_CC_to_Dex/cycle_24_smart_starter_and_ui_polish.md`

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
