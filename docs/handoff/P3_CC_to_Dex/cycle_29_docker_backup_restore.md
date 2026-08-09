# Cycle 29: Dockerデータのバックアップ／復元 P3実装・検証報告

[C1: CC(P3) ⇒ Dex(P4)]

`docs/handoff/P2_Dex_to_CC/cycle_29_docker_backup_restore.md` の指示どおり実装・検証した。CCクルー（サブエージェント3体）による独立セルフレビューを実施済み（下記「CCクルー結果」参照）。パスワード等の秘密値は本報告書・チャットのいずれにも記載していない。

## 1. 実装内容

### 1.1 パスワード非露出（第3節対応）

`docker compose exec/cp` の引数には固定のスクリプトパス・コンテナ内パスのみを使い、パスワード・ユーザー名の実値は一切コマンドライン引数へ渡していない。代わりに、コンテナへコピーした小さなPOSIX shスクリプトの中で、コンテナ自身が持つcompose環境変数（`$MYSQL_PASSWORD`等）を`MYSQL_PWD`として一時的に設定し、`mysqldump`/`mysql`を実行する方式にした。

```
scripts/db-dump.sh    … MYSQL_PWD="$MYSQL_PASSWORD" exec mysqldump --single-transaction --quick --routines --events --triggers --no-tablespaces -u "$MYSQL_USER" "$MYSQL_DATABASE"
scripts/db-restore.sh … MYSQL_PWD="$MYSQL_PASSWORD" exec mysql --binary-mode=1 -u "$MYSQL_USER" "$MYSQL_DATABASE"
```

バッチ側は `docker compose cp` でこれらのスクリプトをコンテナへコピーし、`docker compose exec -T db sh /tmp/db-dump.sh > backups\...` のように**ファイル経由**で実行する。P2の実装例は `sh -c "..."` へインラインでコマンドを埋め込む形だったが、cmd.exeでの二重引用符ネスト（`\"`）は、このプロジェクトで過去に何度も実機確認済みの既知の破綻要因（Cycle 24のバッチ文字コード問題と同系統のcmd.exeパーサー挙動）のため、**同じ安全性（パスワード非露出・MYSQL_PWD経由）を保ったまま、より単純で実機確認済みの「スクリプトファイル経由」の方式に変更した**。cmd側は単純なファイルパスの引用符だけで済み、ネストした引用符が一切発生しない。

### 1.2 `データのバックアップ.bat`（第4節対応）

- Docker CLI/Engine検出は既存の `作業開始.bat` と同じ方式を再利用。
- `docker compose ps --status running --services` でdb稼働を確認し、稼働していなければ終了。
- `powershell.exe Get-Date -Format yyyyMMdd_HHmmss` でロケール非依存のタイムスタンプを取得。
- dump実行後、終了コードとファイルサイズ（`%%~zF`）の両方を検査。どちらか失敗なら、生成した空/不正ファイルだけを削除して異常終了（既存バックアップには触れない）。
- 成功時は絶対パス・ファイル名・保管先へコピーする案内のみ表示。

### 1.3 `データを復元.bat`（第5節対応）

- `backups\*.sql` を番号付きで列挙（`%%~nxF` でファイル名のみ、ユーザーの手入力パスは一切受け付けない）。
- 番号は `findstr /r "^[1-9][0-9]*$"` で数値のみを許容し、範囲外・非数値は「変更なし」でキャンセル扱い。
- 選択ファイルが0バイトなら中止。
- `yes`（半角小文字完全一致）以外の入力はすべてキャンセルとし、一切データを変更しない。
- **`docker compose stop app` でアプリだけを停止**（dbは止めない）。失敗時は復元しない。
- 復元前に必ず `backup_before_restore_YYYYMMDD_HHMMSS.sql` を同じdumpロジックで作成し、**終了コード0かつ0バイト超でなければ絶対に復元へ進まない**（アプリは停止したまま「復元は未実行」を表示して終了）。
- 復元コマンドが失敗した場合、**自動での再試行はしない**。直前の自動バックアップが存在することと管理者連絡の案内を表示して終了（アプリは停止したまま）。
- 復元成功後だけ `docker compose start app`。起動失敗は復元成功と分けて表示。
- SQLの中身・パスワードは一切echoしない。

Japanese文言はすべて `batch-messages-backup.txt` / `batch-messages-restore.txt`（CP932外部ファイル、`type`で表示）経由とし、`.bat`本体は完全ASCIIで統一（既存の`作業開始.bat`と同じ安全パターン）。Python での非ASCIIバイト0件チェック済み。

### 1.4 専用compose override（第6節対応）

`compose.backup-verify.override.yaml` を新規作成。db/appの`volumes`/`networks`/`ports`をすべて `!override` タグで完全置換し、`budget-backup-verify-db-data`（volume）・`budget-backup-verify-net`（network）・`18098`（ポート）という別名だけを使う。既存の`budget-pilot-db-data`/`budget-pilot-net`/`18080`とは名前が衝突しない。

**CCクルーC（下記）の指摘を受けて、`networks`にも`!override`を追加する修正を行った**（詳細は「発見と対応」参照）。

### 1.5 `.gitignore` / 配布ZIP（第2節・許可範囲）

- `.gitignore`に`backups/`を追加。`git check-ignore -v backups/<実ファイル>`で除外を確認済み。
- 配布ZIP白リスト手順書（`docs/handoff/P2_Dex_to_CC/delivery_zip_distribution_preflight_instructions.md`）に短い追記を行い、`scripts/`は既存の禁止リストで自動的に配布対象外、`backups/`はそもそも白リスト外であることを明記。新規バッチ2本は現時点では白リスト未追加（配布するかどうかはKazumax様の判断事項のため、今回はZIPの再作成を行わずスコープを限定した）。

## 2. 発見と対応（CCクルーC指摘）

受入試験の初回実施時、`compose.backup-verify.override.yaml`のdb/appサービスの`networks:`リストに`!override`を付けていなかったため、Docker Composeのマージ規則により基底`compose.yaml`の`networks`リストと**結合**され、検証用コンテナが`budget-backup-verify-net`に加えて`budget-pilot-net`にも同時接続していた可能性があることを、CCクルーCの指摘で発見した。

この状態で受入試験終了後に`docker compose down`を実行した際、ログに`Network budget-pilot-net Removing`と表示された（`budget-pilot-net`はデータを保持しないリソースであり、次回`docker compose up`時に自動再作成されるため実害はなかったが、意図した「pilot名には一切触れない」を厳密には満たしていなかった）。**実データを保持する`budget-pilot-db-data`（volume）は、この間一貫して一度も削除・変更されていない**（`docker volume ls`で常時確認）。

対応として、`networks`にも`!override`を追加し、さらに`docker compose -p budget-backup-verify ...`でCompose上のプロジェクト名自体も分離するようコメントへ追記した。修正後、`docker inspect`でdbコンテナが`budget-backup-verify-net`のみに接続し、`down`実行時も`budget-backup-verify-net`だけが削除され`budget-pilot-net`には一切触れないことを再検証済み（詳細は「4. Docker実機受入試験」参照）。

## 3. CCクルー結果（3観点セルフレビュー、必須）

サブエージェントを3体起動し、それぞれ独立した観点でレビューさせた。結果はCCが統合し、最終判断はCC（実装者）とDex(P4)が行う（CCクルーはP4の代替ではない）。

### CCクルーA（秘密情報露出）: 検出なし
`データのバックアップ.bat`・`データを復元.bat`・`scripts/db-dump.sh`・`scripts/db-restore.sh`・`compose.backup-verify.override.yaml`・`.gitignore`を確認。コマンド引数へのパスワード実値埋め込みなし、`-p`/`--password=`形式なし、画面・ログへのコマンド全文/変数値/SQL内容の出力なし、`backups/`のGit除外を確認。

### CCクルーB（復元ガード）: 問題なし
`データを復元.bat`のgotoラベル・分岐を通読し、「app停止→安全バックアップ成功確認→復元実行→app起動」の順序が正しいこと、復元失敗時の自動再試行パスが存在しないこと、キャンセル・異常系のいずれの分岐も復元コマンド（mysql呼び出し）に到達する前にreturnしていること、番号入力が列挙済み配列経由のみでパス注入経路がないことを確認。

### CCクルーC（専用volume検証）: 合格（軽微な指摘あり→対応済み）
上記「2. 発見と対応」のnetworks未`!override`問題を発見。実データvolume（`budget-pilot-db-data`）への影響はないと判定しつつ、修正を推奨。CCはこれを採用し、`!override`追加と`-p`分離を実施した（本報告書「2. 発見と対応」参照）。

**主な指摘の採用/不採用**: CCクルーCの指摘（networks `!override`漏れ、プロジェクト名分離推奨）は両方採用し、修正・再検証済み。CCクルーA・Bからの指摘（是正が必要な問題）はなし。

## 4. Docker実機受入試験（第6節、専用volume・修正後の構成で実施）

### 4.1 事前監査

`docker volume ls` / `docker network ls` で `budget-backup-verify` を含む資源が事前に存在しないことを確認してから開始した。

### 4.2 実施した確認項目と結果

| # | 確認項目 | 結果 |
|---|---|---|
| 1 | ダミー活動A（参加者・経費・印刷済み・予算配分1,000,000円・負担金5,000円）を専用環境で作成 | 成功。DB直接確認済み |
| 2 | バックアップA作成 | 成功。中身にA関連データのみ含まれることを`grep`で確認 |
| 3 | ダミー活動B追加、バックアップB作成 | 成功。バックアップBにA・B両方含まれることを確認 |
| 4 | バックアップAを選んで復元 | 成功。復元後DBにAのみ残りBが消えたことを確認。復元前自動バックアップ（`backup_before_restore_...`）が作成されたことも確認 |
| 5 | 直前自動バックアップを選んで復元 | 成功。DBがA+Bの状態へ戻ったことを確認。アプリが再起動しHTTP 200で応答することも確認 |
| 6a | db停止時に復元を試行 | `[ERROR] The db container is not running.`で即中止。データ不変 |
| 6b | 選択キャンセル（0入力） | `Cancelled. Nothing was changed.`で中止。データ不変 |
| 6c | 復元前自動バックアップ失敗時（dumpスクリプトを一時的に欠落させて再現） | `[ERROR] Failed to prepare the safety-backup script. Restore was NOT performed.`で復元へ進まず中止。データ不変。アプリは停止したまま終了（仕様どおり） |
| 6d | 空SQL選択時（0バイトの.sqlをbackupsへ設置） | `[ERROR] The selected file is empty. Nothing was changed.`で中止。データ不変 |
| 7 | `git check-ignore -v backups\<実ファイル>` | 除外を確認済み（本報告書「1.5」参照） |

修正後の構成（`networks`に`!override`追加、`-p budget-backup-verify`でプロジェクト名分離）でも再度隔離状態を検証し、`docker inspect`でdbコンテナが`budget-backup-verify-net`のみに接続していること、`down`時に`budget-pilot-net`が一切対象にならないことを確認した。

### 4.3 対象名の確認と削除

- 検証専用volume: `budget-backup-verify-db-data`（削除済み、`docker volume ls`で削除後に存在しないことを確認）
- 検証専用network: `budget-backup-verify-net`（`docker compose down`で削除済み）
- **削除前後とも `budget-pilot-db-data`（実データvolume）は一度も削除・変更されていないことを`docker volume ls`で確認**。

テストで作成したダミー活動・バックアップファイルはすべて検証後に削除済み。

## 5. compile

- `.\mvnw.cmd -q -DskipTests compile`: 成功。`target/classes/application.properties`の`app.version`が`v1.0.5`で一致することを確認。

Java本体コードの変更はないため`mvnw.cmd test`は対象外（P2指示は`-DskipTests compile`のみを求めている）。

## 6. 差分ファイル

- `データのバックアップ.bat`（新規）
- `データを復元.bat`（新規）
- `scripts/db-dump.sh`（新規）
- `scripts/db-restore.sh`（新規）
- `batch-messages-backup.txt`（新規、CP932）
- `batch-messages-restore.txt`（新規、CP932）
- `compose.backup-verify.override.yaml`（新規）
- `.gitignore`（`backups/`追加）
- `docs/handoff/P2_Dex_to_CC/delivery_zip_distribution_preflight_instructions.md`（Cycle29追記のみ）
- `src/main/resources/application.properties`（`app.version`のみ）

Spring Java本体・Mapper・schema・Excelテンプレート・金額計算・既存の活動/予算/印刷状態ロジック・`compose.yaml`本体・ホストMySQL関連には一切触れていない。

## commit

- commit hash: `848b82e`
