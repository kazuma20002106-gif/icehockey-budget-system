# CURRENT STATUS

## Cycle 26 UI改善: 実装・検証完了、P4レビュー待ち（2026-08-07）

- **内容**: 入力画面の旅費合計列ズレ修正、宿泊費単価スピナー追加（実機検証で発見した`cost-input`クラス不足によるスピナー即クローズ不具合も合わせて修正）、宿泊費泊数初期値0→1、出力画面の未印刷フィルタ警告表示強化。
- **app.version**: `v1.0` → `v1.0.1`
- **P3報告**: `docs/handoff/P3_CC_to_Dex/cycle_26_ui_checklist_polish.md`
- **次担当**: Dex (P4)。上記報告書のDIFFレビューとOK/NG判定。

## Current Cycle

- Cycle 26 (UI & Checklist Polish) - Dex(P4) レビュー待ち

## 次の担当

- **Dex (P4)**: `docs/handoff/P3_CC_to_Dex/cycle_26_ui_checklist_polish.md` を読み、DIFFレビューとOK/NG判定を行う。

## 今回読むべきファイル

1. `AGENTS.md`
2. `manuals/STARTUP_CHECKLIST.md`
3. `docs/PROJECT_RULES.md`
4. `docs/handoff/WORKFLOW_RULES.md`
5. `docs/handoff/P3_CC_to_Dex/cycle_26_ui_checklist_polish.md`

## Stop Conditions

- `ExcelExportService.java` 等のバックエンドコード変更禁止
- `mapper/*.xml` 等のDBスキーマ・I/O変更禁止
- `git reset --hard` / `git restore .` / `git clean` の自動実行禁止
- `git add .` の自動実行禁止
- ホストMySQLの認証情報を聞かない・入力しない・接続しない
- Git履歴書換え・force pushは別途明示承認なしに実行しない

## 履歴アーカイブ
- 古い進捗や過去サイクルの読み物一覧は `docs/handoff/STATUS_ARCHIVE.md` および各 handoff フォルダを参照
