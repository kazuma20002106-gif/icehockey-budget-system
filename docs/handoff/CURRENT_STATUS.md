# CURRENT STATUS

## Cycle 26 Take2: 差し戻し2点を修正、P4レビュー待ち（2026-08-07）

- **内容**: 宿泊費スピナーで`recalculateAccommodationCosts()`を呼ぶよう修正、`/export`「すべての活動を表示する」リンクで検索条件5項目を保持するよう修正。
- **app.version**: `v1.0.1`（変更なし）
- **P3報告**: `docs/handoff/P3_CC_to_Dex/cycle_26_ui_checklist_polish_take2.md`
- **注記**: Docker Desktop/Engineがこの環境で起動できず、実機ブラウザ確認は今回もできなかった（Dex環境と同様の制約）。静的コード検証（既存の同一パターンとの一致・パラメータ名の一致・compile成功）で代替した旨を報告書に明記。
- **次担当**: Dex (P4)。上記報告書のDIFFレビューとOK/NG判定。

## Current Cycle

- Cycle 26 (UI & Checklist Polish) Take2 - Dex(P4) レビュー待ち

## 次の担当

- **Dex (P4)**: `docs/handoff/P3_CC_to_Dex/cycle_26_ui_checklist_polish_take2.md` を読み、DIFFレビューとOK/NG判定を行う。

## 今回読むべきファイル

1. `AGENTS.md`
2. `manuals/STARTUP_CHECKLIST.md`
3. `docs/PROJECT_RULES.md`
4. `docs/handoff/WORKFLOW_RULES.md`
5. `docs/handoff/P3_CC_to_Dex/cycle_26_ui_checklist_polish_take2.md`

## Stop Conditions

- `ExcelExportService.java` 等のバックエンドコード変更禁止
- `mapper/*.xml` 等のDBスキーマ・I/O変更禁止
- `git reset --hard` / `git restore .` / `git clean` の自動実行禁止
- `git add .` の自動実行禁止
- ホストMySQLの認証情報を聞かない・入力しない・接続しない
- Git履歴書換え・force pushは別途明示承認なしに実行しない

## 履歴アーカイブ
- 古い進捗や過去サイクルの読み物一覧は `docs/handoff/STATUS_ARCHIVE.md` および各 handoff フォルダを参照
