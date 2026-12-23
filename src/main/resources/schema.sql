-- ============================================================
-- Cycle 23: 固定DB名の CREATE DATABASE / USE は削除した。
--       接続先DBは接続URL側（Dockerでは MYSQL_DATABASE でMySQLが作成済み）で決まり、
--       このスクリプトは「接続済みのDBへ」テーブルを作る責任だけを持つ。
--       これにより、DB作成権限を持たない専用ユーザーでも初回起動が成功する。
-- ============================================================

-- ============================================================
-- 注意: このスクリプトは毎回起動時に実行される（spring.sql.init.mode=always）。
--       テーブルは IF NOT EXISTS で「無ければ作る」だけにし、DROP はしない。
--       これにより入力したデータは再起動しても保持される（年度集計の前提）。
--       マスタ（補助金区分）だけ INSERT IGNORE で投入する。
-- ============================================================

-- 名簿マスタ
CREATE TABLE IF NOT EXISTS members (
    id INT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    age INT,
    grade VARCHAR(50),
    role VARCHAR(50) DEFAULT '選手', -- '選手' or '指導者'
    departure_point VARCHAR(200)
);

-- 予算種別マスタ
CREATE TABLE IF NOT EXISTS budget_types (
    id INT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    description TEXT
);

-- 事業（プロジェクト）情報
CREATE TABLE IF NOT EXISTS projects (
    id INT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    budget_type_id INT,
    target_category VARCHAR(100), -- '成年男子', '少年男子' など
    event_date DATE NOT NULL,
    location_venue VARCHAR(200),
    location_accommodation VARCHAR(200),
    schedule_content TEXT, -- 日程及び内容
    project_outcome TEXT, -- 事業の成果
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (budget_type_id) REFERENCES budget_types(id)
);

-- 事業参加者
CREATE TABLE IF NOT EXISTS project_participants (
    id INT AUTO_INCREMENT PRIMARY KEY,
    project_id INT NOT NULL,
    member_id INT NOT NULL,
    is_accommodated BOOLEAN DEFAULT FALSE,
    FOREIGN KEY (project_id) REFERENCES projects(id) ON DELETE CASCADE,
    FOREIGN KEY (member_id) REFERENCES members(id)
);

-- 経費情報（個人ごと）
-- Cycle 21: 「1参加者・1事業 = 1精算集約行」を新規DBから強制するため、project_participant_idへ
-- 名前付き一意制約を定義する（既存DB向けの冪等追加は本ファイル末尾のCycle 21セクションを参照）。
CREATE TABLE IF NOT EXISTS expenses (
    id INT AUTO_INCREMENT PRIMARY KEY,
    project_participant_id INT NOT NULL,
    expense_date DATE, -- 期日 (2-6の各行の期日)
    transport_method VARCHAR(100), -- 交通手段 (航空機・バス, 電車・車)
    transport_route VARCHAR(200), -- 区間
    transport_distance_km INT, -- 距離(km)
    transport_cost INT DEFAULT 0, -- 交通費
    accommodation_cost INT DEFAULT 0, -- 宿泊費
    miscellaneous_cost INT DEFAULT 0, -- 雑費
    receipt_date DATE, -- 受領日
    FOREIGN KEY (project_participant_id) REFERENCES project_participants(id) ON DELETE CASCADE,
    UNIQUE KEY uq_expenses_project_participant (project_participant_id)
);

-- Cycle 46: 有料道路代（高速代）の明細。参加者1人の1活動（expenses 1件）に0件以上紐づく。
-- expensesがproject_participantのON DELETE CASCADEで消える際、本テーブルも同一トランザクション内で
-- 自動連動削除される。様式2-6には含めない（別途集計）。
CREATE TABLE IF NOT EXISTS expense_tolls (
    id INT AUTO_INCREMENT PRIMARY KEY,
    expense_id INT NOT NULL,
    sort_order INT NOT NULL DEFAULT 1,      -- 1=往路, 2=復路, 3以降=追加区間
    direction_label VARCHAR(20) NOT NULL,   -- '往路' / '復路' / 'その他'
    route_label VARCHAR(200),               -- 利用区間（例: 宮崎IC～えびのIC）
    amount INT NOT NULL DEFAULT 0,          -- 金額（円、0以上の整数）
    FOREIGN KEY (expense_id) REFERENCES expenses(id) ON DELETE CASCADE
);

-- 経費情報（事業全体）
CREATE TABLE IF NOT EXISTS project_summary_expenses (
    id INT AUTO_INCREMENT PRIMARY KEY,
    project_id INT NOT NULL,
    rental_cost INT DEFAULT 0, -- 借用料
    supplies_cost INT DEFAULT 0, -- 需用費
    parking_cost INT DEFAULT 0, -- 駐車料
    compensation_cost INT DEFAULT 0, -- 報償費
    service_cost INT DEFAULT 0, -- 役務費
    FOREIGN KEY (project_id) REFERENCES projects(id) ON DELETE CASCADE
);

-- 補助金区分マスタ（アプリ動作に必須。既にあれば無視）
INSERT IGNORE INTO budget_types (id, name) VALUES (1, '選手強化費');
INSERT IGNORE INTO budget_types (id, name) VALUES (2, 'トップチーム活用事業');
INSERT IGNORE INTO budget_types (id, name) VALUES (3, 'ふるさと選手活動支援');

-- 学習型距離マスタ（出発地と目的地の組み合わせを記憶）
CREATE TABLE IF NOT EXISTS route_master (
    id INT AUTO_INCREMENT PRIMARY KEY,
    departure VARCHAR(200) NOT NULL,
    destination VARCHAR(200) NOT NULL,
    distance_km INT NOT NULL,
    UNIQUE KEY (departure, destination)
);

-- 操作ユーザーマスタ
CREATE TABLE IF NOT EXISTS users (
    id INT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    phone_number VARCHAR(50) NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- システム設定（active_user_id など）
CREATE TABLE IF NOT EXISTS system_settings (
    setting_key VARCHAR(100) PRIMARY KEY,
    setting_value VARCHAR(255) NOT NULL
);

-- 初期ユーザー登録（id固定なし・氏名+電話番号が未登録の場合のみ）
INSERT INTO users (name, phone_number)
SELECT '齋藤 和明', '090-5288-9928'
WHERE NOT EXISTS (
    SELECT 1 FROM users
    WHERE name = '齋藤 和明'
      AND phone_number = '090-5288-9928'
);

-- active_user_id の初期設定（未設定の場合のみ・既存値は維持）
INSERT INTO system_settings (setting_key, setting_value)
SELECT 'active_user_id', CAST(id AS CHAR)
FROM users
WHERE name = '齋藤 和明'
  AND phone_number = '090-5288-9928'
ORDER BY id
LIMIT 1
ON DUPLICATE KEY UPDATE setting_value = setting_value;

-- Cycle 38: 自家用車ガソリン単価の既定値（初回のみ18を登録。既に利用者が保存した値は上書きしない）
INSERT INTO system_settings (setting_key, setting_value)
VALUES ('default_transport_rate', '18')
ON DUPLICATE KEY UPDATE setting_value = setting_value;

-- 過去データの交通手段マイグレーション（旧複合値 → 新単体値）
UPDATE expenses SET transport_method = '電車'  WHERE transport_method = '電車・車';
UPDATE expenses SET transport_method = '航空機' WHERE transport_method = '航空機・バス';

-- Cycle 8: 新規カラム追加
-- Cycle 18で修正: 「ADD COLUMN IF NOT EXISTS」はMariaDB固有構文でありMySQL(Oracle版)では非対応のため、
--       INFORMATION_SCHEMAでの存在確認＋動的SQLで、MySQLでも安全に冪等追加する（is_printedと同じパターン）。
SET @accommodation_nights_exists = (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'projects' AND COLUMN_NAME = 'accommodation_nights'
);
SET @add_accommodation_nights_sql = IF(@accommodation_nights_exists = 0,
    'ALTER TABLE projects ADD COLUMN accommodation_nights INT DEFAULT 0',
    'SELECT 1');
PREPARE add_accommodation_nights_stmt FROM @add_accommodation_nights_sql;
EXECUTE add_accommodation_nights_stmt;
DEALLOCATE PREPARE add_accommodation_nights_stmt;

SET @travel_misc_cost_exists = (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'project_summary_expenses' AND COLUMN_NAME = 'travel_misc_cost'
);
SET @add_travel_misc_cost_sql = IF(@travel_misc_cost_exists = 0,
    'ALTER TABLE project_summary_expenses ADD COLUMN travel_misc_cost INT DEFAULT 0',
    'SELECT 1');
PREPARE add_travel_misc_cost_stmt FROM @add_travel_misc_cost_sql;
EXECUTE add_travel_misc_cost_stmt;
DEALLOCATE PREPARE add_travel_misc_cost_stmt;

SET @travel_misc_days_exists = (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'project_summary_expenses' AND COLUMN_NAME = 'travel_misc_days'
);
SET @add_travel_misc_days_sql = IF(@travel_misc_days_exists = 0,
    'ALTER TABLE project_summary_expenses ADD COLUMN travel_misc_days INT DEFAULT 0',
    'SELECT 1');
PREPARE add_travel_misc_days_stmt FROM @add_travel_misc_days_sql;
EXECUTE add_travel_misc_days_stmt;
DEALLOCATE PREPARE add_travel_misc_days_stmt;

-- Cycle 12B: 予算管理（内示額）マスタ。決算額は保存せず、既存事業データから都度集計する。
CREATE TABLE IF NOT EXISTS budget_allocations (
    id INT AUTO_INCREMENT PRIMARY KEY,
    fiscal_year INT NOT NULL,
    budget_type_id INT NOT NULL,
    target_category VARCHAR(100) NOT NULL,
    allocated_amount BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uq_budget_allocations_year_type_category (fiscal_year, budget_type_id, target_category),
    FOREIGN KEY (budget_type_id) REFERENCES budget_types(id)
);

-- Cycle 17: 印刷ステータス管理（既存活動・新規活動とも初期値は未印刷）
-- 注意: 「ADD COLUMN IF NOT EXISTS」はMariaDB固有構文でありMySQL(Oracle版)では非対応のため使用しない
--       （Cycle 8のaccommodation_nights等でも同じ構文が使われていたが、実機検証でMySQL 8.0.46でも構文エラーになることを確認した）。
--       INFORMATION_SCHEMAでの存在確認＋動的SQLで、MySQLでも安全に冪等追加する。
SET @is_printed_exists = (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'projects' AND COLUMN_NAME = 'is_printed'
);
SET @add_is_printed_sql = IF(@is_printed_exists = 0,
    'ALTER TABLE projects ADD COLUMN is_printed BOOLEAN NOT NULL DEFAULT FALSE',
    'SELECT 1');
PREPARE add_is_printed_stmt FROM @add_is_printed_sql;
EXECUTE add_is_printed_stmt;
DEALLOCATE PREPARE add_is_printed_stmt;

-- Cycle 21: 既存DBの expenses テーブルに対する一意制約の冪等追加。
-- 「1参加者・1事業 = 1精算集約行」を守らせるための uq_expenses_project_participant を追加するが、
-- 既に project_participant_id が重複している行（複数Expense）が1件でもあれば、DDLを実行しない。
-- データを黙って直したように見せることはせず、アプリ側の保存ガード（ProjectService.hasMultipleExpenses）で
-- 保護する。このスクリプトは毎回起動時に実行され continue-on-error=true のため、
-- 「毎回ALTERを試みてエラーを無視する」実装は禁止（Dex P2指示）。実行前に安全条件を必ず確認する。
SET @expenses_has_duplicates = (
    SELECT COUNT(*) FROM (
        SELECT project_participant_id FROM expenses
        GROUP BY project_participant_id
        HAVING COUNT(*) > 1
    ) AS dup
);
SET @uq_expenses_exists = (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'expenses'
      AND INDEX_NAME = 'uq_expenses_project_participant'
);
SET @add_uq_expenses_sql = IF(@expenses_has_duplicates = 0 AND @uq_expenses_exists = 0,
    'ALTER TABLE expenses ADD UNIQUE KEY uq_expenses_project_participant (project_participant_id)',
    'SELECT 1');
PREPARE add_uq_expenses_stmt FROM @add_uq_expenses_sql;
EXECUTE add_uq_expenses_stmt;
DEALLOCATE PREPARE add_uq_expenses_stmt;

-- Cycle 28 Take3: 年度×補助金区分ごとの負担金・その他収入。対象区分(成年男子等)単位にはしない。
-- 既存年度には行を自動生成しない（初めて保存した区分だけupsertされる）。
CREATE TABLE IF NOT EXISTS yearly_budget_income (
    id INT AUTO_INCREMENT PRIMARY KEY,
    fiscal_year INT NOT NULL,
    budget_type_id INT NOT NULL,
    burden_charge BIGINT NULL,
    other_income BIGINT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uq_yearly_budget_income_year_type (fiscal_year, budget_type_id),
    FOREIGN KEY (budget_type_id) REFERENCES budget_types(id)
);

-- Cycle 46: 有料道路代対応。既存expensesの高速代混入有無は判別できないため、
-- 初回適用時の既定値はLEGACY_UNCONFIRMED（既存のtransport_cost等は1円も変更しない）。
-- 新規登録・利用者が確認して保存したデータはProjectServiceがCONFIRMEDを設定する。
SET @toll_status_exists = (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'expenses' AND COLUMN_NAME = 'toll_status'
);
SET @add_toll_status_sql = IF(@toll_status_exists = 0,
    'ALTER TABLE expenses ADD COLUMN toll_status VARCHAR(20) NOT NULL DEFAULT ''LEGACY_UNCONFIRMED''',
    'SELECT 1');
PREPARE add_toll_status_stmt FROM @add_toll_status_sql;
EXECUTE add_toll_status_stmt;
DEALLOCATE PREPARE add_toll_status_stmt;

SET @toll_confirmed_at_exists = (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'expenses' AND COLUMN_NAME = 'toll_confirmed_at'
);
SET @add_toll_confirmed_at_sql = IF(@toll_confirmed_at_exists = 0,
    'ALTER TABLE expenses ADD COLUMN toll_confirmed_at TIMESTAMP NULL DEFAULT NULL',
    'SELECT 1');
PREPARE add_toll_confirmed_at_stmt FROM @add_toll_confirmed_at_sql;
EXECUTE add_toll_confirmed_at_stmt;
DEALLOCATE PREPARE add_toll_confirmed_at_stmt;

-- Dex(P2) cycle_46_concurrency_contract: projectsの楽観版管理。保存前にクライアントが表示時に
-- 受け取ったeditVersionを送り、同一トランザクションで「UPDATE ... WHERE id=? AND edit_version=?」
-- かつ版を一度だけ進める形でのみ更新を許可し、更新件数が1以外なら競合として全件停止する
-- （ProjectMapper.updateWithVersionCheck / ProjectService参照）。既存行の初期値は0、新規insertも0、
-- 以後の正常な書込（本体保存・印刷ステータス変更）のたびに1ずつ進める。既存の活動・金額・status・
-- tollsの値は一切変更しない。
-- Dex(P4) Take5 NG-24是正: 「列が存在するか」だけを見ると、既存の列が想定外の型・NULL許可・
-- デフォルト値だった場合（手動変更・他ツールでの追加等）でも`SELECT 1`で素通りし、楽観ロックの
-- 前提（NOT NULL・INT・整合した初期値）が壊れたまま起動し得た。
-- Dex(P4) Take6 NG-29是正: Take5のMODIFY COLUMN常時実行は、型を「検出して停止する」のではなく
-- 「毎起動、既存値・定義を変換してしまう」方式であり、P2の『不正な型を検出して安全停止する』
-- 『既存値を変更しない』に反すると指摘された（データ・SQL mode・既存versionにより変換や失敗の
-- 影響が異なり、定義が既に正しい場合もDDLを毎回試みてしまう）。是正として、列が無い場合のみ
-- ADD COLUMNで新設し(初期値0)、既存列がある場合はDATA_TYPE=int かつ IS_NULLABLE=NOの
-- 期待どおりの定義ならDDLを一切実行せず成功させる。期待と異なる(非互換)場合は、既存の値・定義を
-- 一切変更せず、同じ列名へのADD COLUMNを再実行してMySQL自身に
-- 「Duplicate column name 'edit_version'」エラーを発生させ、初期化全体を明示的に安全停止する
-- （MODIFYによる無断変換ではなく、既存状態に触れない形での起動停止）。
-- Dex(P4) Take7 NG-33是正: 期待する定義を明文化する。「互換」と判定する条件は
-- COLUMN_TYPE='int'（DATA_TYPE='int'だけでは`INT UNSIGNED`も'int'と報告されるため区別できない。
-- COLUMN_TYPEは`int unsigned`のようにunsigned/zerofillまで含めた完全な型文字列なので、
-- 符号なし整数への変更もここで非互換として検出できる）かつIS_NULLABLE='NO'の2条件とする。
-- Dex(P4) Take9 NG-36是正: Take7のNG-33是正は「ProjectMapper.insertが常に0を明示するので
-- COLUMN_DEFAULTは互換性に無関係」という通常書込経路だけの根拠で判断したが、現契約
-- （Dex(P2) cycle_46_concurrency_contract）は「既存列のCOLUMN_DEFAULT=0、既存値が非負」までを
-- 含めた安全確認であり、バックアップ・復元等の通常insertを経由しない経路の整合性まで保証する
-- ものではないとDexに指摘された。契約どおり、COLUMN_DEFAULT='0'も互換条件へ含め、さらに
-- 「定義は期待どおりでも既存行の値に負数が混在している」場合も非互換として扱う
-- （定義一致だけでは実際の値の健全性を保証しないため）。いずれの不一致も、既存の値・定義を
-- 一切変更せず、同じ列名へのADD COLUMNを再実行してMySQL自身に
-- 「Duplicate column name 'edit_version'」エラーを発生させ、初期化全体を明示的に安全停止する
-- （MODIFYによる無断変換ではなく、既存状態に触れない形での起動停止）。
-- NG29-EDIT-VERSION-BLOCK-START: この範囲はProjectServiceNg29EditVersionMigrationSafetyTestが
-- classpathから直接読み込んで隔離DBで実行する。マーカーを動かす・削除する場合はテストも合わせて直すこと。
SET @edit_version_exists = (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'projects' AND COLUMN_NAME = 'edit_version'
);
SET @edit_version_matches_expected = (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'projects' AND COLUMN_NAME = 'edit_version'
      AND COLUMN_TYPE = 'int' AND IS_NULLABLE = 'NO' AND COLUMN_DEFAULT = '0'
);
-- 列が存在しない場合(初回起動)は、SELECT COUNT(*) ... WHERE edit_version < 0 を直接書くと
-- MySQLが列解決の段階でエラーにしてしまう(IF()はSQLの分岐であって、存在しない列名の解決自体は
-- 回避できない)。動的SQLで、列が存在する場合のみ実際にedit_versionを参照するSELECTを組み立てる。
SET @check_negative_edit_version_sql = IF(@edit_version_exists = 0,
    'SET @edit_version_has_negative_value = 0',
    'SELECT COUNT(*) INTO @edit_version_has_negative_value FROM projects WHERE edit_version < 0');
PREPARE check_negative_edit_version_stmt FROM @check_negative_edit_version_sql;
EXECUTE check_negative_edit_version_stmt;
DEALLOCATE PREPARE check_negative_edit_version_stmt;
SET @fix_edit_version_sql = IF(@edit_version_exists = 0,
    'ALTER TABLE projects ADD COLUMN edit_version INT NOT NULL DEFAULT 0',
    IF(@edit_version_matches_expected > 0 AND @edit_version_has_negative_value = 0,
        'SELECT 1',
        'ALTER TABLE projects ADD COLUMN edit_version INT NOT NULL DEFAULT 0'));
PREPARE fix_edit_version_stmt FROM @fix_edit_version_sql;
EXECUTE fix_edit_version_stmt;
DEALLOCATE PREPARE fix_edit_version_stmt;
-- NG29-EDIT-VERSION-BLOCK-END
