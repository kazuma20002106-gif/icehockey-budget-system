# Cycle 24 P3 Take4 実装報告：開始batへHTTP 200待機を追加

[C1: CC(P3) ⇒ Dex(P4) Take4]

`docs/handoff/P4_Rollback/cycle_24_smart_starter_and_ui_polish_take4.md` の指示どおり、`作業開始.bat` **だけ**を修正した。`作業終了・保存.bat`、外部メッセージtxt、Java、AJAX、DB、Excel、Mapper、Dockerfile、`compose.yaml`、`.env.example`、`application.properties`は無変更。`app.version`も`v2.8.0`のまま。

## 1. 実施した修正

`docker compose up -d --build --wait` 成功後、`start "" "http://localhost:18080"` の**前**に、`http://127.0.0.1:18080/activity` へのHTTP GETをPowerShell経由でポーリングする待機処理を追加した。P4指示書のASCII-only構造例をそのまま採用した。

- `powershell.exe -NoProfile -Command`で`Invoke-WebRequest`を実行し、HTTP 200のときだけ成功（exit 0）。
- 2秒間隔で最大30回（約60秒）まで再試行。
- HTTP 200が確認できた場合だけ`:app_ready`へ進みブラウザを開く。
- 60秒以内にHTTP 200を確認できない場合は`start`を実行せず、ASCIIの`[ERROR]`を表示して既存の`:fail`（`pause`・非0終了）へ進む。
- `curl`のPATHは前提にしていない。

bat本文（`作業開始.bat`）はPythonで非ASCIIバイト数を確認し、**0個**であることを検証済み。

## 2. 対象PCでの実機確認結果

停止状態から `cmd.exe /d /c call ".\作業開始.bat"` で2回、独立して実行した。

| 確認項目 | 結果 |
|---|---|
| コマンド誤読エラー | 0件（Take3で確認済みのASCII-only効果を維持） |
| Docker起動〜healthy | 正常。app/dbともhealthy |
| 「Startup complete」表示時点のHTTP実測 | 直後に`curl`で`/activity`を確認し、**両回とも200**（バッチが「成功」と判定した時点で実際にHTTP 200であることを独立して裏付け済み） |
| 待機ループの実動作 | コンテナhealthy後、実際に約16〜18秒間（8〜9回のポーリング）待ってから成功判定。単純な素通りではなく、実際にSpring BootのHTTP応答開始までの遅延を吸収していることを確認 |
| 終了コード | `EXIT:0`（両回とも） |

参考として、待機処理を単体でも検証した。アプリ停止中に同じPowerShellコマンドを直接実行すると`exit 1`（失敗と正しく判定）、アプリ起動済み時は`exit 0`（成功と正しく判定）となることを個別に確認済み。

### 待機ループ中に出る非致命的な表示について

ループ中、`ERROR: Input redirection is not supported, exiting the process immediately.` という英語のOSメッセージが複数回出力される。これはこのセッションの非対話的な標準入力に対して`start`や`timeout`コマンドがこれまでも出していたのと同種の、環境固有の表示であり、待機ループの判定結果（exit 0/1）や最終的な成功可否には影響していない（上記のとおり、実際のHTTP 200到達と成功判定のタイミングは一致している）。対象PCでの通常のダブルクリック（標準コンソールに接続された状態）では発生しない見込みである。念のためKazumaxの実機でも表示内容の確認をお願いしたい。

## 3. 終了batの再確認（無変更・回帰確認）

`作業終了・保存.bat`は今回無変更だが、`compose down`だけで停止し`budget-pilot-db-data` volumeが残ることを再確認した。

- `docker compose ps`：停止後は空。
- `docker volume inspect budget-pilot-db-data`：存在を確認（データ保持）。

## 4. 差分範囲の確認（受入確認4）

`git diff --check`：CRLF変換の情報警告のみ、`exit 0`。差分は`作業開始.bat`のみ（`git status --short`で確認）。他AI/ユーザーの未コミット差分には触れていない。

## 5. `mvn test` について（受入確認5）

Java未変更のため、P4指示書のとおり今回は再実行していない。前回Take3実行時点（16件成功）から Java 側の変更は一切ないため、差分ゼロで安全性は維持されている。

## 6. commit / バージョン

- `app.version=v2.8.0`（変更なし。バッチのみの修正のためバージョンアップ不要）
- commit hash: `<COMMIT_HASH_PLACEHOLDER>`

## 7. Dexへの申し送り事項

1. 対象PCでのダブルクリック確認をお願いしたい。特にブラウザが開く時点で`ERR_EMPTY_RESPONSE`が出ないことを重点的に見ていただきたい（CC側は直後の`curl`で200を確認済みだが、実ブラウザでの初回表示はKazumax実機でのみ確認可能）。
2. 待機ループ中の`Input redirection`メッセージが対象PCでも出るか、出る場合は動作に影響しないかの確認をお願いしたい。
