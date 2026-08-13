# CURRENT STATUS

## Cycle 34: 最終チェック指摘の一括修正（CC(P3)実装完了・Dex(P4)レビュー待ち）

- **状態**: F-1〜F-7すべて実装完了。予算管理の1フォーム統合保存（空欄=不変、0明示のみ更新、列単位マージ、`BudgetSaveService`で単一トランザクション）、様式2-4の12丸をdrawing XMLレベルで機械移植、様式2-2補助列AM:APの非表示化（値クリアではない）、UI文言4箇所。実装中に自己発見したSpring MVCの重大バグ（単一行・空欄送信で配列が収縮し誤ってinvalid_input判定される不具合）を修正。CCクルー3観点セルフレビューで金額保存側の重大指摘1件（内示額0行の年度で負担金保存が拒否される回帰）が見つかり修正済み。mvn test全件成功（既存の環境ドリフト1件を除く、Cycle 34無関係と実証済み）。Docker pilot実出力で4+1観点すべて確認。`app.version=v1.0.14`。
- **P1設計書**: `docs/handoff/P1_Air_Blueprint/cycle_34_final_check_fixes.md`
- **P2指示書**: `docs/handoff/P2_Dex_to_CC/cycle_34_final_check_fixes.md`
- **P3報告**: `docs/handoff/P3_CC_to_Dex/cycle_34_final_check_fixes.md`
- **次担当**: Dex(P4)。P3報告のDIFFレビューを行うこと。
- **Stop Conditions**: DB schema・mapper変更禁止。ホストDBへ接続しない。配布ZIPを作成しない。`費用書類.xlsx`・帳票全体を置換しない。

---

## リリースゲート: 総合厳格監査 Take3（Hotfix Take2・P4 OK）

- **状態**: 様式2-5の回帰テスト欠落を最小修正し、P4再レビューでOK。`scale`属性なしのOOXML既定値は100であることをDocker実出力XMLで再確認した。2-2-1×3の横幅1ページ固定、2-4=84 / 2-5=属性なし / 2-6=89、金額・DB・原本非干渉を確認。`app.version=v1.0.12`。
- **P4レビュー**: `docs/handoff/P4_Dex_Review/cycle_33_hotfix_221_print_take2.md`
- **次担当**: Kazumax。最終印刷プレビュー確認後、Cycle 29の最終配布ZIP再作成へ進む。（※Cycle 34完了後に合流）

## Cycle 33: 最終リリース前調整（印刷確実化・未入力UI）（本体 P4 OK）

- **状態**: 様式2-1〜2-3の横幅1ページ固定（`fitToHeight=0`で縦は無制限）、ダッシュボードの予算「未入力」/「0円登録」表示区別を実装。Dex(P4)は差分・Docker実出力のExcel構造を照合し **OK** と判定。`app.version=v1.0.10`。

## Cycle 32: 提出帳票の印刷完全性・人数上限ガード（Take2完了・P4 OK）

- **状態**: P4 OK。`app.version=v1.0.9`。上限超過時0バイト出力や図形限定削除は完了済み。

## Current Cycle

- Cycle 34 (Final Check Fixes) - CC(P3)実装完了、Dex(P4)レビュー待ち
- Release Gate Take3 (Hotfix Take2) - Kazumax実機最終確認待ち
- Cycle 33 (Final Polish: Print & UI) - 本体P4 OK
- Cycle 32 (Excel Print & Capacity) - P4 OK
- Cycle 31 (Budget UI & First-use guidance) - Kazumax軽い表示確認済み
- Cycle 30 (Header Layout) - P4 OK、Kazumax軽い表示確認待ち
- Cycle 29 (Docker Backup & Restore) - P4最終OK。最終ZIP再作成は全体完了後

## 次の担当

- **Dex(P4)**: `docs/handoff/P3_CC_to_Dex/cycle_34_final_check_fixes.md` を読み、DIFFレビューを行う。

## 今回読むべきファイル

1. `AGENTS.md`
2. `docs/PROJECT_RULES.md`
3. `docs/handoff/WORKFLOW_RULES.md`
4. `docs/handoff/P3_CC_to_Dex/cycle_34_final_check_fixes.md`

## Stop Conditions

- `mapper/*.xml` 等のDBスキーマ変更や保存ロジック変更は行わない。
- 復元時に `backup_before_restore_...` の自動取得が失敗した場合、**絶対に**復元処理へ進んではならない。（別Cycle）
- `docker compose` の `db` コンテナ以外に対してコマンドを発行してはならない（ホストDBへの接続禁止）。
- `git reset --hard` / `git restore .` / `git clean` の自動実行禁止
- ホストMySQLの認証情報を聞かない・入力しない・接続しない
- Git履歴書換え・force pushは別途明示承認なしに実行しない

## 履歴アーカイブ
- 古い進捗や過去サイクルの読み物一覧は `docs/handoff/STATUS_ARCHIVE.md` および各 handoff フォルダを参照
