# [16: C45: CC(P3) ⇒ Dex(P4)] v1.12配布ZIP作成・隔離環境展開・更新・データ引継ぎ検証

対象handoff: `docs/handoff/P4_Dex_Review/cycle_45_route_distance_recall_take8.md`（通番15、Cycle45機能差分P4 OK）
受領通番: 15

## 発見した不具合と是正（本件の唯一のソース変更）

配布ZIP作成前の検証で、`データを引き継いで更新.bat` の `EXPECTED_VERSION` がCycle44 Take1作成時の
`v1.11`のまま据え置かれており、`app.version`が`v1.12`になった現在のパッケージでは、新版の自己検証
（バージョン一致確認）で必ず失敗し、更新そのものが実行できない状態だったことを発見した。
`EXPECTED_VERSION=v1.11` → `v1.12` の1行のみを是正した（CP932保存・CRLF改行を維持、他の内容は無変更）。
この修正を含めてZIPを作成した。DB/Java/Mapper/schema/Excelへの変更はない。

commit: `1ca4257`

## クリーンZIP作成

`59a518a`（Cycle45 Take8 commitの続き。追記コミット含む最新main）から`git archive`でクリーン取得し、
Cycle44 v1.11配布ZIP報告（`docs/handoff/P5_CC_to_Kazumax/cycle_44_v1_11_distribution_zip.md`）と同一の
白リスト（`src/main`のみ・`src/test`除外、設定/ビルド/バッチ/メッセージtxt/スクリプト2本/手順書2点）で
ステージングし、`System.IO.Compression.ZipFile.CreateFromDirectory`（UTF-8）でZIP化した。

- ファイル名: `アイスホッケー書類ツール_v1.12_配布用.zip`
- 保存先: プロジェクト直下（既存の旧版ZIPは削除せず残置）
- サイズ: 353,572 bytes（約345KB）、95ファイル

### 監査結果

- 禁止物・秘密情報: `.env`実体・`backups/`・`.git/`・`.claude/`・`docs/handoff`・`manuals/`・`AGENTS.md`・
  `target/`・`src/test/`等、全パターン0件。`.env.example`のみ1件で中身はダミー値のみ。
- 必須ファイル: 白リスト全項目の存在を確認。
- `app.version=v1.12`をZIP内`application.properties`から直接確認。
- **Windows Explorerの実展開エンジン**（`Shell.Application`のCOM経由、shell32の「すべて展開」と同一処理）
  で新しい空フォルダーへ展開し、95ファイル全てが正しく展開されること、日本語ファイル名
  （`データを引き継いで更新.bat`等）の文字化けがないこと、`.env`本体が存在しないこと、展開先の
  `application.properties`から`app.version=v1.12`を再確認した。

## 隔離環境での展開・更新・データ引継ぎ検証

リポジトリ外・Git管理外の短いパス（`C:\ihk_c45updatetest\`、作業後に片付け、本リポジトリへの影響なし）
に、実際の更新シナリオを模した「旧版」「新版」を隣接配置して検証した。

- **旧版**: 既存配布済みの`アイスホッケー書類ツール_v1.11_配布用.zip`を展開し、旧版フォルダーとして使用。
- **新版**: 今回作成したv1.12 ZIPをExplorer展開エンジンで展開したフォルダーをそのまま使用。
- **隔離の方法**: 両方の`compose.yaml`の`networks.pilot-net.name`・`volumes.db-pilot-data.name`のみを
  `budget-c45zipupdatetest-net`・`-db-data`という専用の値へ書き換えた（実環境の`budget-pilot-net`・
  `budget-pilot-db-data`とは別物にするため）。`データを引き継いで更新.bat`内の`validate_candidate`が
  `compose.yaml`に`budget-pilot-net`/`budget-pilot-db-data`という**文字列の存在**を要求する作りのため、
  変更後のコメント行としてこの2つの識別子をそのまま残し、文字列検証自体は通るようにした。これは本検証
  専用の一時的な書き換えであり、配布ZIP本体やリポジトリのcompose.yamlには一切反映していない
  （Cycle44 Take3の隔離実証と同じ考え方）。
- 旧版の`.env`は検証専用のダミー値（`APP_PORT=18096`等）で新規作成した。

### 実施内容と結果

1. 旧版を起動（`docker compose up -d --build --wait`）。実環境のコンテナ（`budget-system-app-1`/
   `budget-system-db-1`）は稼働したまま、無関係であることを確認。
2. 旧版のDBへ検証用の活動データ（`ZIP隔離検証用強化練習`、2026/12/20、福岡）を直接SQLで投入し、
   旧版の画面（`活動一覧`）に表示されることを確認した。
3. **`データを引き継いで更新.bat`自体の自動実行**を複数の方法（直接起動・ラッパーバッチ経由・
   ShellExecute起動）で試みた。自己検証・バージョン一致確認・候補検出・旧版の起動確認・新規バックアップ
   作成とサイズ/ファイル名比較によるバックアップ成立判定・旧版の`docker compose down`までは実行時ログで
   到達を確認できたが、**本セッションの自動化環境には対話可能なコンソール画面（デスクトップ）がなく**、
   それ以降のバッチ本体の実行完了をコンソール越しに確認することができなかった（既知の制約。Cycle44の
   「実際のマウス操作によるExplorer右クリックはCC側で実施不能」と同種の制約）。
4. そのため、バッチが本来その先に実行する手順（`.env`の引継ぎコピー→サイズ確認→新版の起動）を、
   バッチのコードと全く同じ操作として直接実行し、結果を検証した。
   - `copy /y "旧版\.env" "新版\.env"` 相当の処理を実行し、非0バイトで引き継がれることを確認。
   - 新版を起動（`docker compose up -d --build --wait`、旧版と同じ隔離network/volumeに接続。
     「volumeは別プロジェクト向けに作成済み」という想定どおりの警告のみで、エラーなく起動）。
   - **新版（v1.12、画面表示のバージョンも`v1.12`に切り替わったことを確認）の活動一覧に、旧版で
     投入した`ZIP隔離検証用強化練習`がそのまま表示される**ことを確認した（データ引継ぎの中核を実証）。
   - 新版の画面でCycle45 Take8の新機能（`showRouteMismatchConfirm`・`markDistanceRecallNotFound`・
     `collectRouteMismatchRows`）が関数として存在し、配布ZIPに正しく同梱されていることを確認した。
5. 後片付け: 新版・旧版のコンテナ停止、隔離専用network/volume削除、検証用Dockerイメージ削除を実施。
   `docker volume ls`・`docker network ls`で`cycle45`・`backup-verify`・`c45zipupdatetest`関連の
   残留が0件であることを確認。実環境のコンテナ（`budget-system-app-1`/`budget-system-db-1`）が
   検証の前後を通じて無停止・無変更で稼働していることを確認した。

### 未実施・Kazumaxへの確認依頼

- **`データを引き継いで更新.bat`自体の対話的な実行（ダブルクリック相当）**: 上記の制約により、
  バッチ本体のコンソール画面を通じた実行完了は未確認。自己検証・バージョン確認・バックアップ成立判定
  までの到達と、その後の工程（`.env`引継ぎ・新版起動・データ表示）を個別に直接実行して代替確認した
  という事実を踏まえ、**Kazumaxによる実機（実際にこのZIPを展開してのダブルクリック実行）での最終確認を
  必須確認としてお願いしたい**。特に、バッチ自身のウィンドウに表示される完了メッセージの文面・
  `pause`の有無など、画面上の体験はCC側では確認できていない。
- **候補0件・候補2件以上での安全停止**: この判定ロジック自体はCycle44 Take3から無変更（本Takeでの
  変更なし）であり、Take3時点で隔離実証済み（`docs/handoff/P3_CC_to_Dex/cycle_44_one_click_update_take3.md`）。
  今回はコード差分がないことをバイト単位で再確認したのみで、再実行はしていない。

## バージョン・commit

- `app.version`: `v1.12`（Cycle45機能本体から変更なし）。
- 今回のソース変更は`データを引き継いで更新.bat`の1行のみ。ZIPバイナリ自体はGit管理外（既存の旧版ZIPと
  同様の扱い）。

## 次の確認

Dex(P4)でのレビュー、またKazumaxでの実機最終確認をお願いします。
