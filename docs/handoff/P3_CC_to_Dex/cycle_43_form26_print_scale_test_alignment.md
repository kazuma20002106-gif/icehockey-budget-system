# Cycle 43: 様式2-6印刷倍率テスト期待値是正 P3報告書

P2確定どおり、**テストコード・版番号・本報告書・CURRENT_STATUS.mdのみ**を変更した。`src/main/java/**`、`書類.xlsx`、DB、mapper、schema、保存処理、金額計算、活動データ、`ExcelExportServiceTest.java`の該当2箇所（Javadocと2-6アサーション）以外は一切変更していない。

## 実装前の必須照合（原本実測）

P2記載の正本値を、`src/main/resources/書類.xlsx`をPythonで直接読み込んで再確認した。

| 確認対象 | 実測値 | P2記載値 |
|---|---|---|
| シート名 | `様式２－６　事業別領収書１` | 一致 |
| 印刷倍率 | `92` | 一致（92%） |
| 印刷範囲 | `'様式２－６　事業別領収書１'!$A$1:$AN$53` | 一致（`A1:AN53`） |

その後、`ExcelExportServiceTest.java`内の`89`を`rg`（Grep）で検索し、Javadoc（旧216行目）と`2-6_`分岐のアサーション（旧262行目）の2箇所のみであることを確認した。他に対象となる`89`は存在しない。

## 修正した正確な行

- Javadocコメント（`annualClosingBook_form24to26_printSettingsUnchangedByHotfix`直前）: 「2-6=89%」→「2-6=92%」に修正し、Cycle 43でテスト期待値のみを新原本の実測値92%へ是正した理由を追記した。
- アサーション: `assertEquals((short) 89, sheet.getPrintSetup().getScale(), name + " scale should remain 89")` → `assertEquals((short) 92, sheet.getPrintSetup().getScale(), name + " scale should remain 92 (Cycle 43: aligned to new template's actual value)")`

## 変更ファイル一覧・禁止領域の無変更確認

- `src/test/java/com/miyazaki/icehockey/budgetsystem/service/ExcelExportServiceTest.java`（上記2箇所のみ）
- `src/main/resources/application.properties`（`app.version`のみ）
- 本報告書、`CURRENT_STATUS.md`

`git diff --name-only`で上記4件（実質2ファイル+ドキュメント2件）のみであることを確認した。`src/main/java/**`、`書類.xlsx`、mapper、schemaに差分は無い。なお作業前後の`git status`で、本Cycleと無関係な大量の未追跡ファイル・マニュアル関連の既存変更（`manuals/WORKFLOW_RULES.md`廃止等、Cycle42以前から存在）を確認したが、一切手を加えていない。

## 検証結果

### ローカルビルド検証（Docker不使用）

1. `.\mvnw.cmd -q -DskipTests compile` → 成功。
2. `.\mvnw.cmd -q -DskipTests test-compile` → 成功。
3. `target/classes/application.properties`の`app.version`が`v1.10`であることを確認。
4. `git diff --check`（対象2ファイル）→ 実質無出力（警告0件）。

### Docker Desktop障害からの復旧経緯

作業中、Docker Desktopが起動シーケンス中に毎回クラッシュする状態を発見した。原因は`%LOCALAPPDATA%\Docker\run\`配下および`%LOCALAPPDATA%\docker-secrets-engine\`配下に残っていた、Windows APIから削除不能な壊れたUnix socket特殊ファイル（`dockerInference`、`engine.sock`等、いずれも予期しないエラーダイアログで「Quit」「Reset to factory defaults」のみが選択肢という状態）だった。該当ディレクトリを2回リネームして退避（`run_broken_20260904`・`docker-secrets-engine_broken_20260904`として保存、削除はしていない）し、Kazumaxの許可を得た上でDocker Desktopを再起動したところ、WSL2エンジンのブートストラップが正常に進行し復旧した。

### Docker pilotでの`mvn test`実行結果（P2必須検証1〜3、実施済み）

1. **変更前（89%期待）のベースライン再確認**: `git checkout e90ae85 -- ExcelExportServiceTest.java`で一時的にCycle 42時点の89%期待版へ戻し、単体テスト`annualClosingBook_form24to26_printSettingsUnchangedByHotfix`をDocker pilot内（ホスト名`db`、`budget-pilot-net`、ユーザー`pilot_user`）で実行。**`2-6_選手強化費_成年男子_① scale should remain 89 ==> expected: <89> but was: <92>`で失敗**を再現し、Cycle 42報告の内容と一致することを確認した。
2. **変更後（92%期待）の単体テスト**: `git checkout HEAD -- ExcelExportServiceTest.java`でCycle 43の是正版へ戻し、同じ単体テストを再実行。**成功（`MVN_EXIT_CODE=0`）**。
3. **全件テスト**: `mvn -B test`をDocker pilot内で実行し、**全クラス完走・`MVN_EXIT_CODE=0`、出力にERROR/FAILURE行なし**（`mvn -q`は失敗時のみ詳細出力するため、無出力での正常終了は全件成功を意味する）。

なお、Docker接続先ホスト名は過去のP3報告で「budget-pilot-db」と記載していたが、実際の`compose.yaml`のサービス名エイリアスは`db`（`budget-system-db-1`とのDNSエイリアス）であることを今回確認した。今後のDocker pilot検証コマンドではホスト名`db`を使うこと。

## ビルド・完了条件（P2記載分の充足状況）

1. 変更前後の`git status --short`確認、他担当の未追跡ファイル・変更は一切ステージしていない。→ 満たす。
2. `git diff --check`（対象ファイルのみ）が実質無出力。→ 満たす。
3. `mvnw.cmd -q -DskipTests compile`・`test-compile`成功、`app.version=v1.10`一致。→ 満たす。
4. Docker pilotでの`mvn -B test`実行（`Failures:0/Errors:0`確認）。→ **満たす**（上記のとおり実施・成功）。

## 版番号・コミット

- `app.version`: `v1.09` → `v1.10`
- commit hash: a10f5c5
