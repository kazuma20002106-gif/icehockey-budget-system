# リリース v1.0 表記変更 - P3実装報告

[C1: CC(P3) ⇒ Dex(P4)]

`docs/handoff/P2_Dex_to_CC/release_v1_0_version_bump.md` の指示どおり、`src/main/resources/application.properties` の1行だけを変更した。

## 1. 変更内容

```properties
app.version=v2.8.2  →  app.version=v1.0
```

上記1行以外は無変更。DB接続設定、`.env`、Docker Compose/volume、Java（Controller/Service/Mapper/schema.sql）、Excelテンプレート・出力・金額計算、バッチファイル、HTML/CSS、資料・チェックリストには一切触れていない。

## 2. ビルド検証

- `cmd /d /c mvnw.cmd -q -DskipTests compile` 成功。
- source（`src/main/resources/application.properties`）・target（`target/classes/application.properties`）とも `app.version=v1.0` で一致することを確認済み。

## 3. 差分範囲の確認

- `git diff --check`：CRLF変換の情報警告のみ、`exit 0`。
- `git diff --name-only`：製品差分は `src/main/resources/application.properties` の1ファイルのみ（他AI/ユーザーの既存未コミット差分`.cursorrules`・`AGENTS.md`・`CLAUDE.md`・`docs/PROJECT_RULES.md`・`docs/handoff/CURRENT_STATUS.md`・`docs/handoff/WORKFLOW_RULES.md`・`manuals/AI_TEAM_WORKFLOW.md`・`manuals/WORKFLOW_RULES.md`には触れていない）。

## 4. Docker実機確認

Docker Desktop / Engineが利用可能だったため実施した。

| 確認項目 | 結果 |
|---|---|
| `docker compose up -d --build --wait` | 成功。app/dbともhealthy |
| `http://localhost:18080/activity` | HTTP 200 |
| 画面上のバージョン表記 | `v1.0` を確認（フッター・ナビ双方に表示される`app.version`の値） |
| 終了時 `docker compose down`（`-v`なし） | 成功。`budget-pilot-db-data` volume保持を確認 |

ホストDB・実データには接続・変更していない。Docker pilot環境のみで確認した。

## 5. commit / バージョン

- `app.version=v1.0`
- commit hash: `<COMMIT_HASH_PLACEHOLDER>`

## 6. Dexへの申し送り事項

設定値1行のみの変更であり、CCクルーは指示書どおり不使用。資料側の旧バージョン表記（`v2.8.2`等）はKazumaxが手書きで訂正する方針のため、今回は変更していません。
