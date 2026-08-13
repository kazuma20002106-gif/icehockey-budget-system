# v1.0.13 ガイド・提出前案内の改善

実施日: 2026-08-13  
実施者: Dex

## 実装内容

案内UIのみを変更した。金額計算、DB、保存処理、Excel生成処理、出力対象の抽出条件は変更していない。

1. 使い方ガイドの手順を5段階から6段階へ変更した。
   - 操作ユーザー設定
   - 名簿準備
   - 活動を1件登録
   - 予算入力
   - 帳票出力・印刷
   - 年度末決算
2. 予算管理を独立説明し、内示額・負担金・その他収入、空欄と0円、ダッシュボード反映を説明した。
3. 年度末の設定画面・プレビュー画面に、Excelへ印字される操作ユーザー（記入責任者）の確認バナーを追加した。未設定時は警告を表示する。
4. 年度全活動出力が絞り込み条件を無視することをガイドへ追加した。
5. バックアップ・復元バッチの使い分けをガイドへ追加した。
6. 旅行雑費の入力欄へ「1人1日あたりの単価 × 日数 × 名簿人数（自動）」を併記した。
7. 画面版を v1.0.13 とした。

## 検証結果

- Dockerで再ビルド・起動成功（app=healthy、DB=healthy）。
- `/guide` HTTP 200、v1.0.13、予算手順、バックアップ案内を実画面で確認。
- `/export/year/setup?year=2026` HTTP 200、v1.0.13、記入責任者「齋藤 和明」の表示を実画面で確認。
- 1265px実効幅で横スクロールなし。
- Mavenテストはネットワークを許可して2回実行を試みた。テスト実行プロセスの出力取得が実行環境側で途中終了したため、テスト完走のexit codeはこのセッションでは確定できなかった。一方、Docker image build時の `mvn -DskipTests clean package` は成功している。

## 差分ファイル

- `src/main/resources/application.properties`
- `src/main/resources/templates/guide/index.html`
- `src/main/resources/templates/activity/form.html`
- `src/main/resources/templates/export/year_setup.html`
- `src/main/resources/templates/export/year_preview.html`

上記以外のアプリ本体ファイルは変更していない。
