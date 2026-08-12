# CURRENT STATUS

## Cycle 33: 最終リリース前調整（印刷確実化・未入力UI）（CC実装完了・Dex(P4)レビュー待ち）

- **状態**: 様式2-1〜2-3の横幅1ページ固定(fitToHeight=0で縦は無制限に明示訂正、P2の「呼ばない」指示だとOOXML既定値1で再度縦圧縮バグを起こすため)、ダッシュボードの予算「未入力」/「0円登録」表示区別を実装。P2記載の対象メソッド`buildCombinedWorkbook`は誤記で正しくは`buildAnnualClosingWorkbook`と判明、訂正して実装。mvn test全件成功、CCクルー3観点セルフレビューいずれも「採用」。`app.version=v1.0.10`。
- **P3報告**: `docs/handoff/P3_CC_to_Dex/cycle_33_final_polish.md`
- **次担当**: Dex(P4)。DIFFレビューを行う。P2との2点の差異（対象メソッド・fitToHeight）を必ず確認すること。

## リリースゲート: 総合厳重監査 Take2（NG・Cycle 33設計完了）

- **状態**: 数値代表値・日付一本化・2-4〜2-6の印刷設定は確認済み。ただし、様式2-1〜2-3のA4一枚印刷が保証されておらず、予算未入力が赤字表示に見えるため、リリースは保留中。
- **監査報告**: `docs/handoff/P4_Rollback/release_readiness_comprehensive_audit_take2_2026-08-12.md`

## Cycle 32: 提出帳票の印刷完全性・人数上限ガード（Take2完了・P4再レビュー待ち）

- **状態**: P4差し戻し(NG-1: 図形8個限定削除の厳密テスト不足／NG-2: 上限超過時0バイト出力テスト不足)に対応。本体実装コードは無変更、テスト強化のみで解消（原因は原本テンプレートに一部区分の選択丸が元々存在しないという既存制約であり、Cycle32の新規バグではないと判明）。mvn test全件成功、CCクルー3観点セルフレビューいずれも「採用」。`app.version=v1.0.9`。
- **P3報告(Take2)**: `docs/handoff/P3_CC_to_Dex/cycle_32_excel_print_capacity_take2.md`
- **次担当**: Dex(P4)。Take2の再レビューを行う。（※現在最優先はCycle 33のP2）

## Cycle 31: 予算管理の入力性・初見導線の改善（P4 OK）

- **状態**: P4 OK。`app.version=v1.0.7`。
- **Kazumax確認**: 軽い確認。予算管理の金額欄へマウスを重ね、1円ずつの矢印が出ず直接入力できることを確認。

## Current Cycle

- Cycle 33 (Final Polish: Print & UI) - Dex(P4) レビュー待ち
- Cycle 32 (Excel Print & Capacity) - Dex(P4) Take2レビュー待ち
- Cycle 31 (Budget UI & First-use guidance) - Kazumax軽い表示確認済み
- Cycle 30 (Header Layout) - P4 OK、Kazumax軽い表示確認待ち
- Cycle 29 (Docker Backup & Restore) - P4最終OK。最終ZIP再作成は全体完了後

## 次の担当

- **Dex(P4)**: `docs/handoff/P3_CC_to_Dex/cycle_33_final_polish.md` を読み、DIFFレビューを行う。

## 今回読むべきファイル

1. `AGENTS.md`
2. `docs/PROJECT_RULES.md`
3. `docs/handoff/WORKFLOW_RULES.md`
4. `docs/handoff/P3_CC_to_Dex/cycle_33_final_polish.md`

## Stop Conditions

- `mapper/*.xml` 等のDBスキーマ変更や保存ロジック変更は行わない。
- 復元時に `backup_before_restore_...` の自動取得が失敗した場合、**絶対に**復元処理へ進んではならない。（別Cycle）
- `docker compose` の `db` コンテナ以外に対してコマンドを発行してはならない（ホストDBへの接続禁止）。
- `git reset --hard` / `git restore .` / `git clean` の自動実行禁止
- ホストMySQLの認証情報を聞かない・入力しない・接続しない
- Git履歴書換え・force pushは別途明示承認なしに実行しない

## 履歴アーカイブ
- 古い進捗や過去サイクルの読み物一覧は `docs/handoff/STATUS_ARCHIVE.md` および各 handoff フォルダを参照
