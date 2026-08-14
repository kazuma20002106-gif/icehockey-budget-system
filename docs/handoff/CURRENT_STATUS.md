# CURRENT STATUS

## マニュアル最適化・大統合タスク（Dex担当）

- **状態**: 複数ファイル（`WORKFLOW_RULES`, `AI_TEAM_WORKFLOW`など）に重複して散らばるチームルールを一本化し、トークン消費を削減するBlueprintをAir(P1)が作成。マニュアル整備はDexが管轄しているため、Dexにレビュー・統合実装までを一任する。
- **P1設計書**: `docs/handoff/P1_Air_Blueprint/manual_optimization_v2.md`
- **対象**: `docs/handoff/WORKFLOW_RULES.md`と`manuals/AI_TEAM_WORKFLOW.md`の削除、`manuals/WORKFLOW_RULES.md`への完全統合、`AGENTS.md`等の参照パス修正。
- **次担当**: Dex。Blueprintをレビューし、そのまま不要ファイルの削除と統合実装まで完了させること。

## Cycle 36: 提出漏れ・金額漏れを防ぐリリース安全修正（CC(P3)実装完了・Dex(P4)レビュー待ち）

- **状態**: Dex(P2)承認の指示書 `cycle_36_release_safety_fixes.md` に従い、CC(P3)がF-1(旧2-2導線非表示)・F-2(scope=all_year往復保持)・F-3(操作ユーザー未設定時のサーバー停止)・F-4(報償費UI可視化)・F-5(非正式活動名の様式2-4出力停止)を実装した。`書類.xlsx`・Mapper/SQL・金額計算式・版番号・ZIPは変更していない。実装中、pilot DBの複製検知テスト用データ（`[コピー] 強化練習`）で既存回帰テスト2件がF-5と衝突することが判明し、正式名のみを対象とするよう既存テストを補正した。mvn test全92件成功(Docker pilot)。Docker pilot実出力でF-1〜F-5すべてを確認。`app.version=v1.0.18`のまま。
- **P1設計書**: `docs/handoff/P1_Air_Blueprint/cycle_36_release_safety_fixes.md`
- **P2指示書**: `docs/handoff/P2_Dex_to_CC/cycle_36_release_safety_fixes.md`
- **P3報告**: `docs/handoff/P3_CC_to_Dex/cycle_36_release_safety_fixes.md`
- **次担当**: Dex(P4)。P3報告のDIFFレビューと、金額・DB・Excel非干渉、全停止ガード(F-1〜F-5)の妥当性確認を行うこと。

## 緊急差し戻し: 様式2-4 原本値残存3件（P4 OK）

- **状態**: 参加人員「計」（左R19/右AI19）を必ず数値出力、`clearSide24()`の左右非対称バグ（右面クリア時に左面R19/T19を誤って消す）を修正、任意3項目（宿舎名/日程及び内容/事業の成果）NULL時の空欄化、summary欠損時の施設等経費5項目の初期値0化を実装。`writeSafeNumeric`への数式除去処理追加（89箇所へ影響）もDex(P4)がOK判定済み。commit `c8011e5f929c8156eeffe2ddb366cc34adfd6a89`（app.version v1.0.18）。
- **P4報告**: `docs/handoff/P4_Dex_Review/urgent_form24_participant_total_stale_template.md`
- **ZIP/提出**: Cycle 36完了・P4 OKまで引き続き禁止。

## Cycle 35: 印刷設定の原本復元（P4 OK・Kazumax印刷確認済み）

- **状態**: 6シート全件のpageSetUpPr/pageSetupがバイト単位で原本と完全一致することを確認。mvn test全61件成功。`app.version=v1.0.17`。ZIP作成・提出は禁止を継続。

## Cycle 34: 最終チェック指摘の一括修正（Take3 P4 OK・Kazumax最終確認保留中）

- **状態**: Take3対応完了。`app.version=v1.0.16`。Kazumaxの最終Excel目視確認は保留中。

## リリースゲート: 総合厳格監査 Take3（Hotfix Take2・P4 OK）

- **状態**: 2-2-1×3の横幅1ページ固定、2-4=84 / 2-5=属性なし(100) / 2-6=89、金額・DB・原本非干渉を確認。`app.version=v1.0.12`。

## Current Cycle

- マニュアル最適化タスク - Dex 作業待ち
- Cycle 36 (Release Safety Fixes) - CC(P3)実装完了、Dex(P4)レビュー待ち
- 緊急差し戻し (Form 2-4 Stale Template Fix) - P4 OK
- Cycle 35 (Print Setup Restore) - P4 OK、Kazumax印刷プレビュー確認待ち
- Cycle 34 (Final Check Fixes) - Take3 P4 OK、Kazumax実機確認保留中
- Release Gate Take3 (Hotfix Take2) - Kazumax実機最終確認待ち

## 次の担当

- **Dex**: マニュアル最適化タスク（`manual_optimization_v2.md`）のレビューと統合実装。および、Cycle 36 P3報告（`docs/handoff/P3_CC_to_Dex/cycle_36_release_safety_fixes.md`）のP4レビュー。

## 今回読むべきファイル

1. `AGENTS.md`
2. `docs/PROJECT_RULES.md`
3. `docs/handoff/WORKFLOW_RULES.md`
4. 担当に応じた各種handoffファイル

## Stop Conditions

- `mapper/*.xml` 等のDBスキーマ変更や保存ロジック変更は行わない。
- 復元時に `backup_before_restore_...` の自動取得が失敗した場合、**絶対に**復元処理へ進んではならない。（別Cycle）
- `docker compose` の `db` コンテナ以外に対してコマンドを発行してはならない（ホストDBへの接続禁止）。
- `git reset --hard` / `git restore .` / `git clean` の自動実行禁止
- ホストMySQLの認証情報を聞かない・入力しない・接続しない
- Git履歴書換え・force pushは別途明示承認なしに実行しない

## 履歴アーカイブ
- 古い進捗や過去サイクルの読み物一覧は `docs/handoff/STATUS_ARCHIVE.md` および各 handoff フォルダを参照
