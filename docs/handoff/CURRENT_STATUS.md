# CURRENT STATUS

## リリースゲート: 総合厳格監査 Take3（NG-1: 2-2-1印刷設定・CC実装完了・Dex(P4)レビュー待ち）

- **状態**: 様式2-2-1×3（選手強化費/トップチーム活用/ふるさと）へ、既存の`applyAnnualBasePrintSettings`ヘルパーを再利用して横幅1ページ固定・縦無制限(`fitHeight=0`)を追加。scale(73/99/83%)は無変更。Docker実出力で6シート全ての印刷設定を実測確認、mvn test全件成功、CCクルー3観点いずれも実装内容は「採用」。`app.version=v1.0.11`。
- **P3報告**: `docs/handoff/P3_CC_to_Dex/cycle_33_hotfix_221_print.md`
- **次担当**: Dex(P4)。DIFFレビュー・Docker実出力の再照合を行う。

## Cycle 33: 最終リリース前調整（印刷確実化・未入力UI）（本体 P4 OK）

- **状態**: 様式2-1〜2-3の横幅1ページ固定（`fitToHeight=0`で縦は無制限）、ダッシュボードの予算「未入力」/「0円登録」表示区別を実装。Dex(P4)は差分・Docker実出力のExcel構造を照合し **OK** と判定。`app.version=v1.0.10`。
- **補足**: 総合厳格監査で発覚した2-2-1の漏れは、上記のHotfixとして対応中。

## Cycle 32: 提出帳票の印刷完全性・人数上限ガード（Take2完了・P4 OK）

- **状態**: P4 OK。`app.version=v1.0.9`。上限超過時0バイト出力や図形限定削除は完了済み。

## Current Cycle

- Release Gate Take3 (Hotfix) - Dex(P4) レビュー待ち
- Cycle 33 (Final Polish: Print & UI) - 本体P4 OK、Hotfix実装完了
- Cycle 32 (Excel Print & Capacity) - P4 OK
- Cycle 31 (Budget UI & First-use guidance) - Kazumax軽い表示確認済み
- Cycle 30 (Header Layout) - P4 OK、Kazumax軽い表示確認待ち
- Cycle 29 (Docker Backup & Restore) - P4最終OK。最終ZIP再作成は全体完了後

## 次の担当

- **Dex(P4)**: `docs/handoff/P3_CC_to_Dex/cycle_33_hotfix_221_print.md` を読み、DIFFレビュー・Docker実出力の再照合を行う。

## 今回読むべきファイル

1. `docs/handoff/P3_CC_to_Dex/cycle_33_hotfix_221_print.md`
2. `docs/PROJECT_RULES.md`
3. `docs/handoff/WORKFLOW_RULES.md`

## Stop Conditions

- `mapper/*.xml` 等のDBスキーマ変更や保存ロジック変更は行わない。
- 復元時に `backup_before_restore_...` の自動取得が失敗した場合、**絶対に**復元処理へ進んではならない。（別Cycle）
- `docker compose` の `db` コンテナ以外に対してコマンドを発行してはならない（ホストDBへの接続禁止）。
- `git reset --hard` / `git restore .` / `git clean` の自動実行禁止
- ホストMySQLの認証情報を聞かない・入力しない・接続しない
- Git履歴書換え・force pushは別途明示承認なしに実行しない

## 履歴アーカイブ
- 古い進捗や過去サイクルの読み物一覧は `docs/handoff/STATUS_ARCHIVE.md` および各 handoff フォルダを参照
