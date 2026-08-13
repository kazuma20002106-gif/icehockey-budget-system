# CURRENT STATUS

## Cycle 36: 提出漏れ・金額漏れを防ぐリリース安全修正（P2監査待ち）

- **状態**: リリース直前監査での指摘を受け、Air(P1)が対象5点のBlueprintを作成した。CC(P3)の緊急修正と並行して設計を先行中。
- **対象**: 旧2-2導線非表示、scope=all_year往復保持、操作ユーザー未設定時の出力停止、報償費のUI追加、複製活動名の出力停止ガード。
- **P1設計書**: `docs/handoff/P1_Air_Blueprint/cycle_36_release_safety_fixes.md`
- **次担当**: Dex(P2)。上記Blueprintを監査し、CC向けの安全な実装指示書を作成すること。

## 緊急差し戻し: 様式2-4 原本値残存3件（CC(P3)修正完了・Dex(P4)レビュー待ち）

- **状態**: 参加人員「計」（左R19/右AI19）を必ず数値出力、`clearSide24()`の左右非対称バグ（右面クリア時に左面R19/T19を誤って消す）を修正、任意3項目（宿舎名/日程及び内容/事業の成果）NULL時の空欄化、summary欠損時の施設等経費5項目の初期値0化を実装。実装中、原本テンプレートの複数セル（AI19・D34/U34等）が数式付きで、POIのsetCellValue()が数式を残したままキャッシュ値だけ書き換えることを発見し、`writeSafeNumeric`へ数式除去処理を追加（89箇所へ影響するためCCクルーで副作用なしを確認済み）。mvn test全67件成功。Docker pilot実出力でR19/AI19/D34が数式なしの確定数値であることを確認。`app.version=v1.0.18`。
- **修正指示**: `docs/handoff/P4_Rollback/urgent_form24_participant_total_stale_template.md`
- **P3報告**: `docs/handoff/P3_CC_to_Dex/urgent_form24_participant_total_stale_template.md`
- **次担当**: Dex(P4)。P3報告のDIFFレビューと、`writeSafeNumeric`の数式除去という範囲拡大の妥当性確認を行うこと。
- **Stop Conditions**: ZIP作成・提出はこの修正のDex(P4) OKが出るまで禁止。

## Cycle 35: 印刷設定の原本復元（P4 OK・Kazumax印刷確認済み）

- **状態**: 6シート全件のpageSetUpPr/pageSetupがバイト単位で原本と完全一致することを確認。mvn test全61件成功。`app.version=v1.0.17`。ZIP作成・提出は禁止を継続。

## Cycle 34: 最終チェック指摘の一括修正（Take3 P4 OK・Kazumax最終確認保留中）

- **状態**: Take3対応完了。`app.version=v1.0.16`。Kazumaxの最終Excel目視確認は保留中。

## リリースゲート: 総合厳格監査 Take3（Hotfix Take2・P4 OK）

- **状態**: 2-2-1×3の横幅1ページ固定、2-4=84 / 2-5=属性なし(100) / 2-6=89、金額・DB・原本非干渉を確認。`app.version=v1.0.12`。

## Current Cycle

- Cycle 36 (Release Safety Fixes) - Dex(P2) 監査フェーズ
- 緊急差し戻し (Form 2-4 Stale Template Fix) - CC(P3)修正完了、Dex(P4)レビュー待ち
- Cycle 35 (Print Setup Restore) - P4 OK、Kazumax印刷プレビュー確認待ち
- Cycle 34 (Final Check Fixes) - Take3 P4 OK、Kazumax実機確認保留中
- Release Gate Take3 (Hotfix Take2) - Kazumax実機最終確認待ち

## 次の担当

- **Dex(P2)**: `docs/handoff/P1_Air_Blueprint/cycle_36_release_safety_fixes.md` を読み、CC向けの安全な実装指示書（P2）を作成する。
- **CC(P3)**: 緊急差し戻しの修正を並行して進める。

## 今回読むべきファイル

1. `AGENTS.md`
2. `docs/PROJECT_RULES.md`
3. `docs/handoff/WORKFLOW_RULES.md`
4. `docs/handoff/P1_Air_Blueprint/cycle_36_release_safety_fixes.md`

## Stop Conditions

- `mapper/*.xml` 等のDBスキーマ変更や保存ロジック変更は行わない。
- 復元時に `backup_before_restore_...` の自動取得が失敗した場合、**絶対に**復元処理へ進んではならない。（別Cycle）
- `docker compose` の `db` コンテナ以外に対してコマンドを発行してはならない（ホストDBへの接続禁止）。
- `git reset --hard` / `git restore .` / `git clean` の自動実行禁止
- ホストMySQLの認証情報を聞かない・入力しない・接続しない
- Git履歴書換え・force pushは別途明示承認なしに実行しない

## 履歴アーカイブ
- 古い進捗や過去サイクルの読み物一覧は `docs/handoff/STATUS_ARCHIVE.md` および各 handoff フォルダを参照
