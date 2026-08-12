# CURRENT STATUS

## リリースゲート: 総合厳格監査 Take3（NG-1: 2-2-1印刷設定・Hotfix Take2完了・Dex(P4)再レビュー待ち）

- **状態**: Hotfix本体（2-2-1×3の横幅1ページ固定）はP4が実装・Docker実出力を確認済みだったが、P2必須の様式2-5回帰テストが欠落していたためTake2差し戻しに。CCは`ExcelExportServiceTest.java`のみへ2-5の回帰アサーションを追加（実装ソース無変更）。追加時、期待scale値を当初「0」で実装したが実DB検証で失敗し、OOXML既定値は実際には「100」（fitToWidth/fitToHeightの既定値1とは別）であることが判明したため訂正した。mvn test全件成功、Docker実出力でも2-4=84/2-5=scale属性なし(既定100)/2-6=89を再確認、CCクルー3観点いずれも「採用」。`app.version=v1.0.12`。
- **P3報告(Take2)**: `docs/handoff/P3_CC_to_Dex/cycle_33_hotfix_221_print_take2.md`
- **次担当**: Dex(P4)。Take2の再レビューを行う。

## Cycle 33: 最終リリース前調整（印刷確実化・未入力UI）（本体 P4 OK）

- **状態**: 様式2-1〜2-3の横幅1ページ固定（`fitToHeight=0`で縦は無制限）、ダッシュボードの予算「未入力」/「0円登録」表示区別を実装。Dex(P4)は差分・Docker実出力のExcel構造を照合し **OK** と判定。`app.version=v1.0.10`。
- **補足**: 総合厳格監査で発覚した2-2-1の漏れは、上記のHotfixとして対応中。

## Cycle 32: 提出帳票の印刷完全性・人数上限ガード（Take2完了・P4 OK）

- **状態**: P4 OK。`app.version=v1.0.9`。上限超過時0バイト出力や図形限定削除は完了済み。

## Current Cycle

- Release Gate Take3 (Hotfix Take2) - Dex(P4) 再レビュー待ち
- Cycle 33 (Final Polish: Print & UI) - 本体P4 OK、Hotfix Take2完了
- Cycle 32 (Excel Print & Capacity) - P4 OK
- Cycle 31 (Budget UI & First-use guidance) - Kazumax軽い表示確認済み
- Cycle 30 (Header Layout) - P4 OK、Kazumax軽い表示確認待ち
- Cycle 29 (Docker Backup & Restore) - P4最終OK。最終ZIP再作成は全体完了後

## 次の担当

- **Dex(P4)**: `docs/handoff/P3_CC_to_Dex/cycle_33_hotfix_221_print_take2.md` を読み、Take2の再レビューを行う。

## 今回読むべきファイル

1. `docs/handoff/P3_CC_to_Dex/cycle_33_hotfix_221_print_take2.md`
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
