# Cycle 24 P3 Take3 実装報告：ASCII-only最小batで実行経路を確定・外部CP932メッセージ検証

[C1: CC(P3) ⇒ Dex(P4) Take3]

`docs/handoff/P4_Rollback/cycle_24_smart_starter_and_ui_polish_take2.md` の指示どおり、A（ASCII-only最小batで実行経路を先に確定）→B（成功後だけ外部CP932メッセージを検証）の順で進めた。Java・AJAX・DB・Excel・Mapper・Docker設定は無変更。`app.version`も`v2.8.0`のまま。

## 1. A. ASCII-only最小batの実証結果 — 成功

`作業開始.bat`と`作業終了・保存.bat`のbat本文を、`rem`コメント・`echo`メッセージ・ラベル名すべてASCII文字だけに書き換えた（Docker CLI解決、Engine待機60秒上限、`.env`非上書き、`compose config --quiet`→`up -d --build --wait`→成功時のみブラウザ起動、`compose down`のみ(`-v`なし)、失敗時`pause`という安全ロジックは無変更）。Pythonで両ファイルのバイト列を確認し、**非ASCIIバイト0個**であることを検証済み。

対象PCで、次の4通りの実行方法すべてで**コマンド誤読エラー0件・想定どおりの終了コード**を確認した。

| 実行方法 | 作業開始.bat | 作業終了・保存.bat |
|---|---|---|
| `cmd.exe /d /c call ".\XXX.bat"`（このプロジェクトのP4がこれまで使ってきた再現方法と同一） | 誤読エラーなし。ビルド〜起動〜成功メッセージまで正常出力。`EXIT:0` | 誤読エラーなし。停止まで正常出力。`EXIT:0` |
| `Start-Process`によるデタッチプロセス起動（対話シェルを継承しない、二重クリックに最も近い方法。標準出力はファイルへリダイレクト） | 誤読エラーなし。`EXITED with code 0` | 誤読エラーなし。`EXITED with code 0` |

各実行後、次を確認した。

- `docker compose ps`：開始後はapp/dbともhealthy、終了後はどちらも存在しない。
- `http://localhost:18080/activity`：開始後にHTTP 200。
- `docker volume inspect budget-pilot-db-data`：終了後も一貫して存在（データ保持）。

末尾に`エラー: 入力のリダイレクトはサポートされていません。処理プロセスを終了します。`という1行が毎回出るが、これはbatの`start ""`／`timeout`コマンドが、このセッションの非対話的な標準入力に対して出す既知のOS側メッセージであり、終了コードは`0`のまま、コンテナの起動・停止・volume保持のいずれにも影響していない。対象PCでの通常の実機ダブルクリック（標準入力が通常のコンソールに接続された状態）では発生しない見込みである。

**結論：ASCII-onlyにしたことで、このプロジェクトでこれまで再現していた「日本語部分をコマンドとして誤読する」不具合が解消した。** 実行基盤自体の問題ではなく、bat本文の非ASCII（日本語）文字が原因だったことが、この対照実験で裏付けられた。

## 2. B. 外部CP932メッセージ方式の検証 — 実行は成功、表示内容の目視確認はできず

Aが成功したため、指示どおりB（`type`による外部日本語メッセージ）を検証した。

- 新規ファイルは指示どおり最小限の2個：`batch-messages-start.txt`（開始bat用）、`batch-messages-stop.txt`（終了bat用）。いずれもCP932で保存し、Pythonで置換文字（U+FFFD）が含まれないことを確認済み。
- bat側の追加はASCIIの1行のみ：`if exist "%~dp0batch-messages-start.txt" type "%~dp0batch-messages-start.txt"`（終了batも同様）。動的なエラー詳細は引き続きASCIIのまま、日本語ファイルには入れていない。
- 上記1節と同じ4通りの実行方法すべてで、`type`実行を含めて**誤読エラー0件・終了コード0**を確認した。ビルド・起動・停止・volume保持もすべて正常。

**表示内容そのものの目視確認について**：`type`で出力されたテキスト、および`type ... > file`でファイルへ書き出してCP932で読み直したテキストのいずれも、このセッションの報告経路を通すと文字化けして見える。一方、このセッションで無関係なOS生成の日本語メッセージ（`chcp`コマンド自身の出力）は同じ経路で正しく表示された。この非対称性から、cmd.exeの実行自体（誤読の有無、終了コード、Docker状態）は上記のとおり正しく確認できているが、**「画面に映る日本語の文字が実際に正しく読めるか」だけは、このセッションの報告経路の制約により最終確認できていない**。

これは安全動作（起動失敗時にブラウザを開かない、失敗時は`pause`で止まる、データを消さない等）には影響しない、表示上の懸念に限定される。対象PCでダブルクリックした際に、バナー部分の日本語（「アイスホッケー収支報告システムを起動します。」等）が正しく読めるかだけ、実機で1回目視確認いただきたい。もし文字化けする場合は、この2行の`type`呼び出しをコメントアウトするだけでASCII-only版（1節で確認済み・安全動作確定済み）に戻せる。

## 3. 直接コマンドでの検証結果

| 確認項目 | 結果 |
|---|---|
| `docker compose config --quiet`（既存`.env`使用） | 成功 |
| `docker compose up -d --wait` | 成功。app/db ともhealthy |
| `http://localhost:18080/activity` | 200 |
| `docker compose down`（`-v`なし） | 成功。volume保持 |

## 4. `mvn test` / `git diff --check`（受入条件1related）

- Docker pilotの`db`コンテナに接続した一時Mavenコンテナからのみ実行。ホストMySQLには未接続。
- 結果：**`Tests run: 16, Failures: 0, Errors: 0` / BUILD SUCCESS**。
- `git diff --check`：CRLF変換の情報警告のみ、`exit 0`。

## 5. 差分範囲の確認（受入条件5）

`git diff 098b7d5..HEAD`の変更対象は、`作業開始.bat`・`作業終了・保存.bat`・新規`batch-messages-start.txt`・`batch-messages-stop.txt`・本報告書のみ。Java・AJAX・DB・Excel・Mapper・`compose.yaml`・Dockerfile・`.env.example`・`application.properties`は無変更。他AI/ユーザーの未コミット差分には触れていない。

## 6. commit / バージョン

- `app.version=v2.8.0`（変更なし。バッチのみの修正のためバージョンアップ不要）
- commit hash: `<COMMIT_HASH_PLACEHOLDER>`

## 7. Dexへの申し送り事項

1. **A（ASCII-only）は実行経路の問題として確定的に解決した**と判断している。誤読エラー・実行失敗はこのTakeで一切発生していない。
2. **B（外部CP932メッセージ）は実行面では安全**だが、表示される日本語の可読性そのものはこのセッションでは目視確認できていない。対象PCで1回、バナーの日本語が正しく読めるかだけ確認いただきたい。文字化けする場合はTake4を待たず、2行の`type`呼び出しをコメントアウトするだけでASCII-only安全版に即座に戻せる旨、Kazumaxへの選択肢として伝えていただきたい。
