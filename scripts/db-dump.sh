#!/bin/sh
# Cycle 29: DBダンプ。パスワードをコマンド引数へ渡さず、コンテナ内の一時環境変数(MYSQL_PWD)で渡す。
# このファイルは docker compose cp でコンテナへコピーし、docker compose exec で実行する。
# MYSQL_USER / MYSQL_DATABASE / MYSQL_PASSWORD はコンテナのcompose環境変数からそのまま参照する。
set -e
MYSQL_PWD="$MYSQL_PASSWORD" exec mysqldump --single-transaction --quick --routines --events --triggers --no-tablespaces -u "$MYSQL_USER" "$MYSQL_DATABASE"
