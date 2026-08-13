# CURRENT STATUS

## Cycle 34: 最終チェック指摘の一括修正（Take3完了・Dex(P4)再レビュー待ち）

- **状態**: Take3対応完了。年度末Excelの様式2-2・様式2-3で、公式印刷範囲直後の`AL`〜右端`AR`（0-based 37-43、旧`AM:AP`より拡張）を非表示化。Kazumaxが目視した`753,459`（様式2-2 AR35のSUM式）等の補助計算値は、値・数式とも削除せず列非表示のみで対応。テスト61件全成功、Docker pilot実出力で両シートの非表示範囲・印刷範囲不変・AR35の式保持を確認。CCクルーセルフレビューで重大な問題なし。`app.version=v1.0.16`。
- **P1設計書**: `docs/handoff/P1_Air_Blueprint/cycle_34_final_check_fixes.md`
- **P2指示書**: `docs/handoff/P2_Dex_to_CC/cycle_34_final_check_fixes.md`
- **P3報告(Take1)**: `docs/handoff/P3_CC_to_Dex/cycle_34_final_check_fixes.md`
- **P4差し戻し(Take2→Take3)**: `docs/handoff/P4_Rollback/cycle_34_final_check_fixes.md` / `docs/handoff/P4_Rollback/cycle_34_final_check_fixes_take3_auxiliary_columns.md`
- **P3報告(Take2)**: `docs/handoff/P3_CC_to_Dex/cycle_34_final_check_fixes_take2.md`
- **P3報告(Take3)**: `docs/handoff/P3_CC_to_Dex/cycle_34_final_check_fixes_take3.md`
- **次担当**: Dex(P4)。Take3の再レビューを行うこと。ZIP作成・提出判定はP4 OK後まで禁止。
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

- Cycle 34 (Final Check Fixes) - Take3完了、Dex(P4)再レビュー待ち
- Release Gate Take3 (Hotfix Take2) - Kazumax実機最終確認待ち
- Cycle 33 (Final Polish: Print & UI) - 本体P4 OK
- Cycle 32 (Excel Print & Capacity) - P4 OK
- Cycle 31 (Budget UI & First-use guidance) - Kazumax軽い表示確認済み
- Cycle 30 (Header Layout) - P4 OK、Kazumax軽い表示確認待ち
- Cycle 29 (Docker Backup & Restore) - P4最終OK。最終ZIP再作成は全体完了後

## 次の担当

- **Dex(P4)**: `docs/handoff/P3_CC_to_Dex/cycle_34_final_check_fixes_take3.md` を読み、Take3のDIFFレビューを行う。

## 今回読むべきファイル

1. `AGENTS.md`
2. `docs/PROJECT_RULES.md`
3. `docs/handoff/WORKFLOW_RULES.md`
4. `docs/handoff/P3_CC_to_Dex/cycle_34_final_check_fixes_take3.md`

## Stop Conditions

- `mapper/*.xml` 等のDBスキーマ変更や保存ロジック変更は行わない。
- 復元時に `backup_before_restore_...` の自動取得が失敗した場合、**絶対に**復元処理へ進んではならない。（別Cycle）
- `docker compose` の `db` コンテナ以外に対してコマンドを発行してはならない（ホストDBへの接続禁止）。
- `git reset --hard` / `git restore .` / `git clean` の自動実行禁止
- ホストMySQLの認証情報を聞かない・入力しない・接続しない
- Git履歴書換え・force pushは別途明示承認なしに実行しない

## 履歴アーカイブ
- 古い進捗や過去サイクルの読み物一覧は `docs/handoff/STATUS_ARCHIVE.md` および各 handoff フォルダを参照
