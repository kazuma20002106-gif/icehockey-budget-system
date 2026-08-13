# CURRENT STATUS

## Cycle 35: 印刷設定の原本復元（CC(P3)実装完了・Dex(P4)レビュー待ち）

- **状態**: 年度末6シート（様式2-1・2-2・2-2-1×3・2-3）への一律印刷設定上書き（fitToPage=true, fitWidth=1, fitHeight=0の強制設定）を完全撤廃し、原本（書類.xlsx）の印刷設定を無加工のまま保持する方式へ変更。Docker pilot実出力で6シート全件のpageSetUpPr/pageSetupがバイト単位で原本と完全一致することを確認。mvn test全61件成功。CCクルー3観点セルフレビューで重大な問題なし。ただし様式2-2-1（トップチーム活用/ふるさと）はfitToPage=1かつfitToWidth/fitToHeight未指定のまま出力されるため、Excel実機での印刷プレビュー目視確認（特に様式2-2）がKazumax側で必須。`app.version=v1.0.17`。ZIP作成・提出は禁止を継続。
- **P1設計書**: `docs/handoff/P1_Air_Blueprint/cycle_35_print_setup_restore.md`
- **P2指示書**: `docs/handoff/P2_Dex_to_CC/cycle_35_print_setup_restore.md`
- **P3報告**: `docs/handoff/P3_CC_to_Dex/cycle_35_print_setup_restore.md`
- **次担当**: Dex(P4)。P3報告のDIFFレビューを行うこと。特に様式2-2-1×3のfitToPage=1状態の妥当性を確認し、Kazumaxへの印刷プレビュー確認依頼を判断すること。
- **Stop Conditions**: DB schema・mapper変更禁止。ホストDBへ接続しない。配布ZIPを作成しない。`費用書類.xlsx`・帳票全体を置換しない。新たに `fitToHeight=1` を指定しない。

---

## Cycle 34: 最終チェック指摘の一括修正（Take3 P4 OK・Kazumax最終確認保留中）

- **状態**: Take3対応完了。年度末Excelの様式2-2・様式2-3で、公式印刷範囲直後の`AL`〜右端`AR`を非表示化。テスト61件全成功、Docker pilot実出力で両シートの非表示範囲・印刷範囲不変・AR35の式保持を確認。`app.version=v1.0.16`。
- **次担当**: Kazumax。P4指定の最終Excel目視確認を行う予定だったが、Cycle 35の不具合対応を優先するため保留。

## リリースゲート: 総合厳格監査 Take3（Hotfix Take2・P4 OK）

- **状態**: 2-2-1×3の横幅1ページ固定、2-4=84 / 2-5=属性なし(100) / 2-6=89、金額・DB・原本非干渉を確認。`app.version=v1.0.12`。（※このHotfix時の `fitToWidth=1, fitToHeight=0` が2-2等へ副作用を及ぼしたため、Cycle 35で是正中）

## Cycle 33: 最終リリース前調整（印刷確実化・未入力UI）（本体 P4 OK）

- **状態**: 本体P4 OK。`app.version=v1.0.10`。

## Cycle 32: 提出帳票の印刷完全性・人数上限ガード（Take2完了・P4 OK）

- **状態**: P4 OK。`app.version=v1.0.9`。

## Current Cycle

- Cycle 35 (Print Setup Restore) - CC(P3)実装完了、Dex(P4)レビュー待ち
- Cycle 34 (Final Check Fixes) - Take3 P4 OK、Kazumax実機確認保留中
- Release Gate Take3 (Hotfix Take2) - Kazumax実機最終確認待ち
- Cycle 33 (Final Polish: Print & UI) - 本体P4 OK
- Cycle 32 (Excel Print & Capacity) - P4 OK
- Cycle 31 (Budget UI & First-use guidance) - Kazumax軽い表示確認済み
- Cycle 30 (Header Layout) - P4 OK、Kazumax軽い表示確認待ち
- Cycle 29 (Docker Backup & Restore) - P4最終OK。最終ZIP再作成は全体完了後

## 次の担当

- **Dex(P4)**: `docs/handoff/P3_CC_to_Dex/cycle_35_print_setup_restore.md` を読み、DIFFレビューを行う。

## 今回読むべきファイル

1. `AGENTS.md`
2. `docs/PROJECT_RULES.md`
3. `docs/handoff/WORKFLOW_RULES.md`
4. `docs/handoff/P3_CC_to_Dex/cycle_35_print_setup_restore.md`

## Stop Conditions

- `mapper/*.xml` 等のDBスキーマ変更や保存ロジック変更は行わない。
- 復元時に `backup_before_restore_...` の自動取得が失敗した場合、**絶対に**復元処理へ進んではならない。（別Cycle）
- `docker compose` の `db` コンテナ以外に対してコマンドを発行してはならない（ホストDBへの接続禁止）。
- `git reset --hard` / `git restore .` / `git clean` の自動実行禁止
- ホストMySQLの認証情報を聞かない・入力しない・接続しない
- Git履歴書換え・force pushは別途明示承認なしに実行しない

## 履歴アーカイブ
- 古い進捗や過去サイクルの読み物一覧は `docs/handoff/STATUS_ARCHIVE.md` および各 handoff フォルダを参照
