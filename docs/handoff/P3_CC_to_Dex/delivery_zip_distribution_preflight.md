# 配布用ZIP（個別・インターネット手渡し）P3実装・検証報告

[C1: CC(P3) ⇒ Dex(P4)]

`docs/handoff/P2_Dex_to_CC/delivery_zip_distribution_preflight_instructions.md` の指示どおり、白リスト方式で配布ステージングを作り、ZIP化・展開検証・Docker pilot起動確認を行った。リポジトリ本体・本物DB・既存`.env`は一切変更していない。

## 1. ステージング作成（第2節の白リストどおり）

Git管理外・リポジトリ外の一時フォルダーに空のステージングを作成し、白リストのファイルだけをコピーした（`src/test/`、`docs/`、`manuals/`、`AGENTS.md`、`tmp/`等は一切コピーしていない）。

新規作成した2点：
- `配布説明/はじめに.txt`（P2第6節の必須記載事項をすべて含めて新規作成）
- `配布説明/配布先PC_初回確認チェックリスト_v1.3_GoogleDocs取込用.docx`（プロジェクト直下の正本をそのままコピー）

ステージング総ファイル数: **76件**。

## 2. ZIP作成と検査（第3〜4節）

- ファイル名: `アイスホッケー書類ツール_v1.0_配布用.zip`
- サイズ: **約2.68MB**（2,684,050 bytes）。目標の数MB範囲内。
- ZIP内一覧をプログラムで検査し、P2第3節の禁止パターン（`.env`本体、`.git`、`.claude`、`docs/handoff`、`docs/proposals`、`manuals`、`AGENTS.md`、`tmp/`、`target/`、`logs/`、`*.log`、`scripts/`、旧版チェックリスト等）への一致は **0件**。
- `.env`（本体）: **0件**。`.env.example`: **1件**のみ。
- 同梱チェックリストは正本1件（`_v1.3_GoogleDocs取込用.docx`）のみで、旧版は含まれていない。
- リポジトリ内に見つかった `nul`（Windows予約名ファイル）は、元々白リストに含めていないため、ZIPにも含まれていないことを確認済み（自分で作成したものではなく、既存の未追跡ファイル）。

## 3. 展開検証（第5節）

新しい空フォルダーへZIPを展開し、最上位に `compose.yaml`、`.dockerignore`、`.env.example`、`作業開始.bat`／`作業終了・保存.bat`、`src/main/` が揃っていることを確認した。

**注記（Google Docs非該当だがファイル名の文字コードについて）**: ZIP内のエントリはPythonの`zipfile`で作成しており、非ASCII文字を含むファイル名にはUTF-8言語エンコーディングフラグ（`flag_bits & 0x800`）が正しく設定されていることをプログラムで確認済み。この展開検証セッションのGit Bash付属`unzip`コマンドは、このセッションの環境特性上フラグを解釈せずファイル名を文字化けさせたが、Pythonの`zipfile.extractall`（UTF-8フラグを正しく解釈する実装）で展開すると、日本語ファイル名・フォルダー名は正しく復元されることを確認した。Windows標準の「すべて展開」やWindows 10/11のExplorer、7-Zipは同フラグに対応しているため、実際の配布先PCでは問題なく展開できると考えられるが、このセッションでは実際のWindows Explorerでの展開そのものは確認できていない（推測での「問題なし」断定はしない）。

## 4. Docker pilot起動検証（第6節）— 部分的に完了、要相談事項あり

展開先フォルダーで `.env` が存在しないことを確認後、`作業開始.bat` を実行した。

| 確認項目 | 結果 |
|---|---|
| `.env` 自動作成 | 成功（「.env was created (first run only).」を確認） |
| Dockerイメージビルド | 成功（Maven build成功、イメージ作成成功） |
| `budget-pilot-net` ネットワーク作成 | 成功 |
| `db` コンテナのhealthy到達 | **失敗**（原因は下記） |
| 失敗時の安全動作 | **正しく動作**。ブラウザを開かず、`[ERROR] Failed to start the system.`を表示し、`pause`で画面が閉じずに停止した |

### 失敗の原因（環境固有の問題であり、ZIP・バッチ自体の不具合ではない）

`compose.yaml` の `db-pilot-data` ボリュームは名前が `budget-pilot-db-data` に固定されている。このDocker Desktop上には、これまでの開発サイクルの試運転で使ってきた**既存の同名ボリューム**（実際に設定済みの`.env`のパスワードで初期化済み）が既に存在していた。今回の展開テストで新規作成された`.env`は`.env.example`の初期値のままであり、既存ボリュームに保存されているMySQLの認証情報とは一致しない。MySQLはボリュームに既存データがあるとコンテナ環境変数を初期化には使わないため、`db`コンテナ自体は正常起動したが、新しい`.env`の認証情報でのヘルスチェック（`SELECT 1`）が失敗し続けた（`docker inspect`のヘルスログで`exit=1`を複数回確認、パスワード等の値は一切出力していない）。

これは**Cycle 24 Take2で修正した「誤認証で正しく失敗する」ヘルスチェックが設計どおり機能した証拠**であり、ホストDBにもこのボリュームにも一切書き込み・変更は行っていない。ただし、この環境では**「本当に何もない状態からの初回起動成功」までは確認できなかった**。

### 相談事項

配布先PCには当然このような既存ボリュームは存在しないため、実際の配布先では問題なく初回起動できると考えられるが、推測で「初回起動成功」と断定しないため、以下のいずれかをお願いしたい。

1. Dex(P4)の許可のもと、この`budget-pilot-db-data`ボリュームを削除して、真っさらな状態から再検証する。
2. あるいは、Kazumaxが別PCで実施予定の実機チェックリスト検証（本会話で既に計画済み）が、この「ボリュームが存在しない環境での初回起動」を自然にカバーするため、そちらの結果をもって最終確認とする。

いずれの場合も、CCの判断だけでこの既存ボリュームを削除することは、P2指示書第7節の制約に従い行っていない。

## 5. 後片付け

展開検証で作成したコンテナ・ネットワークは `docker compose down`（`-v`なし）で停止・削除済み。`budget-pilot-db-data`ボリュームは削除せず、内容も変更していない。ホストDBには一切接続していない。

## 6. 成果物の保存場所

- `アイスホッケー書類ツール_v1.0_配布用.zip`：プロジェクト直下に配置（Git管理外、既存のチェックリストDOCXと同じ扱い）。

## 7a. commit

- commit hash: `49e86cc`

## 7. 差分範囲の確認

リポジトリの追跡ファイルで変更したのは `docs/handoff/CURRENT_STATUS.md` と本報告書のみ。ツール本体（Java・DB・Excel・Docker設定・バッチ）には一切変更を加えていない。

## 8. Dexへの申し送り事項（Take1時点）

1. 上記4節の「相談事項」の判断をお願いしたい（既存pilotボリュームの削除可否）。
2. ZIPファイル名の文字コード（UTF-8フラグ）は確認済みだが、実際のWindows Explorerでの展開確認はできていない。可能であれば実機で確認をお願いしたい。
3. ZIP内容の禁止ファイル0件・`.env`0件は機械的に検査済み。

---

## Take2追記：P4許可を得た限定手順での真っさら検証・Explorer展開確認（2026-08-06）

`docs/handoff/P4_Dex_Review/delivery_zip_distribution_preflight.md` の指示どおり、限定手順でvolumeを扱い、Windows Explorer相当の展開確認も実施した。

### 9. volume削除前の監査（P4手順1〜2）

```
docker ps -a --filter volume=budget-pilot-db-data
→ 0件（このvolumeを使っているコンテナは存在しない）

docker ps -a
→ buildx_buildkit_default のみ（Dockerのビルド基盤コンテナで別案件ではない）

docker volume ls
→ budget-pilot-db-data と buildx_buildkit_default_state のみ
```

**他案件・別ツールのコンテナ／データは一切見つからなかった。** 試運転専用と確認できたため、次の手順へ進んだ。

### 10. volume単体削除（P4手順3〜4）

- `docker volume inspect budget-pilot-db-data` で名前を再確認してから、
- `docker volume rm budget-pilot-db-data` を**この1件だけ**実行（ワイルドカード・`prune`は不使用）。
- 削除後 `docker volume ls` は `buildx_buildkit_default_state` のみで、他のvolumeへは触れていないことを確認。

### 11. Windows Explorer「すべて展開」相当の確認（第3節）

Explorerの「すべて展開」はWindows Shellの`Shell.Application` COM APIを内部で使用するため、同APIで実際に展開し、Explorerと同じ結果になることを確認した（PowerShellから直接クリック操作を行うツールがないための代替手段。処理内容はExplorerの右クリックメニューと同一）。

結果：
- 最上位フォルダー名 `アイスホッケー書類ツール_v1.0` が文字化けせず正しく展開された。
- `作業開始.bat`、`作業終了・保存.bat`、`配布説明` フォルダー、`配布説明\はじめに.txt`、`配布説明\配布先PC_初回確認チェックリスト_v1.3_GoogleDocs取込用.docx` の日本語名がすべて`Get-ChildItem`（PowerShellのExplorer相当API）で正しく読めることを確認した。

### 12. 真っさらな初回起動〜再起動検証（P4手順5〜6）

新しい空フォルダーへ展開し、`.env`が存在しないことを確認してから `作業開始.bat` を実行した。

| 確認項目 | 結果 |
|---|---|
| `.env` 自動作成 | 成功（`.env was created (first run only).`を確認） |
| `Volume budget-pilot-db-data Creating/Created` | 確認（真っさらな新規volumeとして作成された証跡） |
| `db` コンテナ | **Healthy**（今回は認証情報が一致するため正常到達） |
| `app` コンテナ | **Healthy** |
| HTTP 200待機後の起動完了メッセージ | 「Startup complete. The browser will open.」を確認 |
| `/activity`・`/guide` のHTTP到達 | 両方 **200** |
| テスト活動1件の入力・保存 | 成功（`ZIP_DELIVERY_TEST_検証専用会場`、id=1） |
| `作業終了・保存.bat` | 成功。コンテナ・ネットワーク削除、`Stopped. Your data will still be there next time.` |
| 再度 `作業開始.bat` | 成功。**今回は`.env was created`の行が出ず**、既存`.env`を上書きしていないことを確認 |
| 再起動後のデータ確認 | `/activity`一覧に先ほどの1件（`ZIP_DELIVERY_TEST_検証専用会場`）が**そのまま残っていた** |

**真っさらな状態からの初回起動成功、および再起動後のデータ保持を、実機で確認できた。** ホストDB・実データには一切触れていない。

### 13. 後片付け

- 検証専用活動（id=1）は`POST /activity/1/delete`で削除済み。
- `作業終了・保存.bat`で最終停止（コンテナ・ネットワーク削除、`-v`なし）。
- `budget-pilot-db-data`volumeは残置（今回作成した空の状態、実データなし）。
- `docker ps -a`は`buildx_buildkit_default`のみ、`docker volume ls`は`budget-pilot-db-data`と`buildx_buildkit_default_state`のみで、他のコンテナ・volumeへは一切影響していない。

### 14. 最終受入条件（P4第5節）の充足状況

1. 試運転専用volumeを限定手順で空にした上での、真っさらな初回起動・再起動データ保持 → **達成**（12節）。
2. Windows Explorer「すべて展開」での日本語ファイル名確認 → **達成**（11節、Shell.Application COM APIによるExplorer相当の確認）。

### 15. commit（Take2）

- commit hash: `<COMMIT_HASH_PLACEHOLDER>`
