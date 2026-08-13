# Docker クイックスタート（ローカル試運転版）

> **このバージョンは「ローカル試運転版」です。**
> 外部への共有・インターネット公開・Docker Hub等への登録はしないでください。
> 本物の活動データを入れる前提の環境ではありません。

---

## 1. Docker が使えるか確認する

Docker Desktop を起動してから、次を実行します。

```bash
docker version
```

`Client` と `Server` の両方が表示されればOKです。`Server` が出ない場合は Docker Desktop がまだ起動中なので、少し待ってから再実行してください。

```bash
docker compose version
```

### `docker` コマンドが見つからない場合（Windows）

`docker : 用語 'docker' は…認識されません` のように出る場合は、DockerがPATHに登録されていません。次の順で対処します。

**手順1: 新しいターミナルを開いて再確認する**

Docker Desktop のインストール直後はPATHが反映されていないことがあります。PowerShell を一度閉じて開き直し、もう一度確認してください。

```powershell
docker version
```

**手順2: それでも見つからない場合、そのPowerShellセッションだけPATHへ追加する**

```powershell
$env:PATH = "$env:LOCALAPPDATA\Programs\DockerDesktop\resources\bin;" + $env:PATH
docker version
```

この方法は**今開いているPowerShellウィンドウの中だけ**で有効です。ウィンドウを閉じると元に戻ります。以降の `docker compose ...` も同じウィンドウで実行してください。

> Windowsのユーザー環境変数・システム環境変数（設定画面のPATH）は、この手順では変更しません。恒久的に登録したい場合は Docker Desktop の再インストールか、Windowsの設定から本人の判断で行ってください。

なお、Docker Desktop の場所が上記と異なる場合は、`Docker Desktop.exe` があるフォルダ配下の `resources\bin` を指定してください。

## 2. 設定ファイルを用意する（初回だけ）

Windows の PowerShell / コマンドプロンプトでは次を実行します。

```powershell
copy .env.example .env
```

作成した `.env` を開き、**パスワード2つ（`MYSQL_PASSWORD` と `MYSQL_ROOT_PASSWORD`）を自分で決めた値に変更**してください。
この2つは Docker 内の試運転用DB専用です。ホストPCの本物のMySQLのパスワードは書かないでください。

`.env` はGit管理外です。

## 3. 設定に誤りがないか確認する

```bash
docker compose config --quiet
```

何も表示されなければOKです。エラーが出る場合は `.env` の記入漏れです。

## 4. 起動する

```bash
docker compose up -d --build --wait
```

## 5. ブラウザで開く

```
http://localhost:18080
```

## 6. ログを見る

```bash
docker compose logs --tail 200 app db
```

## 7. 停止する（データは残ります）

```bash
docker compose down
```

DBのデータは名前付きvolume（`budget-pilot-db-data`）に保存されているため、停止・再起動しても消えません。

## 8. プログラムを更新したとき

```bash
docker compose up -d --build --wait
```

イメージだけが差し替わり、DBのデータはそのまま保持されます。

---

## データについての注意

- **名前付きvolumeは「永続化」であって「バックアップ」ではありません。** volumeを削除すればデータも消えます。大事な記録は別途控えを取ってください。
- `docker compose down -v` はvolumeごと削除する操作です。**通常の停止では使わないでください。** データを意図的に全消しする場合だけ使います。

## バックアップ・復元（データのバックアップ.bat / データを復元.bat）

- **目的**: 入力済みの活動・金額・名簿などのデータを、誤操作やPCの不具合から守るための控えを作ります。
- **実行する時期**: 大きな変更やPC移行の前、年度末提出の前など、区切りのタイミングで「データのバックアップ.bat」を実行してください。
- **成功確認**: 実行後に「Backup complete.」と表示され、`backups` フォルダーへ新しいファイルが作成されていれば成功です。作成したファイルは、USBメモリやクラウドストレージなど、PCとは別の場所にも控えを置いてください。
- **復元の上書き危険**: 「データを復元.bat」を実行すると、選んだバックアップの内容で**現在のデータを上書き**します。復元後に入力した最新のデータへは戻れません。必要な場合だけ、画面の確認に従って慎重に実行してください。
- **復元前の自動バックアップ**: 復元を実行すると、上書きする前の現在のデータを自動的にバックアップしてから復元処理を行います（この自動バックアップに失敗した場合、復元自体は実行されません）。誤った復元をした場合でも、この自動バックアップから元の状態へ戻せます。

## 通常のローカル起動（Dockerを使わない場合）の変更点

Cycle 23 から、DB接続情報は `application.properties` に直接書かず、**環境変数で渡す方式**に変わりました。

そのため、Dockerを使わずに `mvnw spring-boot:run` などで起動する場合は、事前に次の3つの環境変数を設定する必要があります。設定がないと起動に失敗します（誤って意図しないDBへ接続することを防ぐための仕様です）。

- `SPRING_DATASOURCE_URL`
- `SPRING_DATASOURCE_USERNAME`
- `SPRING_DATASOURCE_PASSWORD`

Docker で起動する場合は `compose.yaml` が自動で渡すため、この設定は不要です。
