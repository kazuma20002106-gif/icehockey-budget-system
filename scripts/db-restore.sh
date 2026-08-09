#!/bin/sh
# Cycle 29: DB復元。パスワードをコマンド引数へ渡さず、コンテナ内の一時環境変数(MYSQL_PWD)で渡す。
# 復元対象のSQLは、このスクリプトの標準入力（docker compose execのstdinリダイレクト）から与える。
set -e
MYSQL_PWD="$MYSQL_PASSWORD" exec mysql --binary-mode=1 -u "$MYSQL_USER" "$MYSQL_DATABASE"
