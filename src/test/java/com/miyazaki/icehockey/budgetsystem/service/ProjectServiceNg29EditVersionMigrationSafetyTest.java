package com.miyazaki.icehockey.budgetsystem.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Dex(P4) Take6 NG-29・Take7 NG-33・Take9 NG-36是正: schema.sqlのedit_version列マイグレーション
 * （NG29-EDIT-VERSION-BLOCK-START/ENDマーカー間）が、実MySQLに対して「列がなければADD」
 * 「期待どおりの既存列ならDDLなしで成功」「非互換な既存列は値・定義を一切変更せず明示的に
 * 起動停止する」の3通りで実際に動くこと、および「期待どおり」の判定条件（COLUMN_TYPE='int'
 * かつIS_NULLABLE='NO'かつCOLUMN_DEFAULT='0'、さらに既存値に負数が混在していない）が、
 * DATA_TYPEだけでは区別できないINT UNSIGNEDとの違いや、定義は一致していても既存値が非負でない
 * ケースを含めて正しく機能することを、本番・通常テストのDBとは別の使い捨てスキーマで検証する
 * （本番/通常テストのprojectsテーブルには一切触れない）。schema.sqlの文字列をテストへ複製せず、
 * classpathの実ファイルから対象範囲をそのまま読み込んで実行するため、schema.sql側の変更と
 * 乖離しない。
 * Dex(P4) Take9 NG-36指摘: Take7時点のCOLUMN_DEFAULT非対象という判断は、ProjectMapper.insertが
 * 常に明示INSERTする通常経路だけを根拠にしており、現契約（Dex(P2) cycle_46_concurrency_contract）
 * が求める「DEFAULT 0・既存値非負」までの安全確認の代わりにはならないと是正された。
 */
@SpringBootTest
class ProjectServiceNg29EditVersionMigrationSafetyTest {

    @Autowired private DataSource dataSource;

    @Test
    void columnMissing_isAddedWithDefaultZero() throws Exception {
        withIsolatedSchema(schema -> {
            execute(schema, "CREATE TABLE projects (id INT PRIMARY KEY AUTO_INCREMENT)");
            execute(schema, "INSERT INTO projects (id) VALUES (1)");

            runEditVersionMigrationBlock(schema);

            query(schema, "SELECT edit_version FROM projects WHERE id = 1", rs -> {
                assertTrue(rs.next());
                assertEquals(0, rs.getInt("edit_version"));
            });
        });
    }

    @Test
    void existingColumnWithExpectedType_isLeftUnchanged_noConversionAttempted() throws Exception {
        withIsolatedSchema(schema -> {
            execute(schema, "CREATE TABLE projects (id INT PRIMARY KEY AUTO_INCREMENT, " +
                    "edit_version INT NOT NULL DEFAULT 0)");
            execute(schema, "INSERT INTO projects (id, edit_version) VALUES (1, 7)");

            runEditVersionMigrationBlock(schema);

            query(schema, "SELECT edit_version FROM projects WHERE id = 1", rs -> {
                assertTrue(rs.next());
                assertEquals(7, rs.getInt("edit_version"),
                        "期待どおりの定義の既存値は変更されてはならない(DDL自体を実行しない)");
            });
        });
    }

    @Test
    void existingColumnWithIncompatibleType_doesNotSilentlyConvert_stopsLoudlyInstead() throws Exception {
        withIsolatedSchema(schema -> {
            // 非互換な既存列(想定外の型・NULL許可)を手動変更・他ツール追加等を模して再現する。
            execute(schema, "CREATE TABLE projects (id INT PRIMARY KEY AUTO_INCREMENT, " +
                    "edit_version VARCHAR(10) NULL)");
            execute(schema, "INSERT INTO projects (id, edit_version) VALUES (1, 'abc')");

            SQLException ex = assertThrows(SQLException.class, () -> runEditVersionMigrationBlock(schema),
                    "非互換な既存列はMODIFYで無断変換せず、ADD COLUMN再実行によるMySQLエラーで" +
                            "初期化を安全停止しなければならない");
            assertTrue(ex.getMessage().contains("Duplicate column"),
                    "想定しているエラーは重複列名によるものであるはず: " + ex.getMessage());

            // 既存の値・定義は一切変更されていない（停止前に部分的なDDL/データ変換が走っていない）。
            query(schema, "SELECT edit_version FROM projects WHERE id = 1", rs -> {
                assertTrue(rs.next());
                assertEquals("abc", rs.getString("edit_version"));
            });
        });
    }

    @Test
    void existingColumnAsUnsignedInt_isTreatedAsIncompatible_stopsLoudly() throws Exception {
        // Dex(P4) Take7 NG-33是正: DATA_TYPEだけを見るとINT UNSIGNEDも'int'と報告され、符号付き
        // との違いを検出できない。COLUMN_TYPEは'int unsigned'のように符号まで含めた文字列を返す
        // ため、これを使って区別できることを確認する。
        withIsolatedSchema(schema -> {
            execute(schema, "CREATE TABLE projects (id INT PRIMARY KEY AUTO_INCREMENT, " +
                    "edit_version INT UNSIGNED NOT NULL DEFAULT 0)");
            execute(schema, "INSERT INTO projects (id, edit_version) VALUES (1, 3)");

            SQLException ex = assertThrows(SQLException.class, () -> runEditVersionMigrationBlock(schema),
                    "符号なし(UNSIGNED)の既存列は、本来の符号付きINTとは異なる定義として非互換扱いし、" +
                            "無断変換せず安全停止しなければならない");
            assertTrue(ex.getMessage().contains("Duplicate column"), ex.getMessage());

            query(schema, "SELECT edit_version FROM projects WHERE id = 1", rs -> {
                assertTrue(rs.next());
                assertEquals(3, rs.getInt("edit_version"));
            });
        });
    }

    @Test
    void existingColumnWithNonZeroDefault_isTreatedAsIncompatible_stopsLoudly() throws Exception {
        // Dex(P4) Take9 NG-36是正: Take7時点では「DEFAULT差異は非互換ではない」としていたが、
        // 現契約(DEFAULT 0)はバックアップ・復元等の通常insertを経由しない経路の整合性まで含むため、
        // Dexの是正によりCOLUMN_DEFAULT='0'も互換条件へ含めるようになった。既存値は変更せず
        // 安全停止することを確認する。
        withIsolatedSchema(schema -> {
            execute(schema, "CREATE TABLE projects (id INT PRIMARY KEY AUTO_INCREMENT, " +
                    "edit_version INT NOT NULL DEFAULT 99)");
            execute(schema, "INSERT INTO projects (id, edit_version) VALUES (1, 5)");

            SQLException ex = assertThrows(SQLException.class, () -> runEditVersionMigrationBlock(schema));
            assertTrue(ex.getMessage().contains("Duplicate column"), ex.getMessage());

            query(schema, "SELECT edit_version FROM projects WHERE id = 1", rs -> {
                assertTrue(rs.next());
                assertEquals(5, rs.getInt("edit_version"), "非互換検出時は既存値を変更してはならない");
            });
        });
    }

    @Test
    void existingColumnWithoutDefaultClause_isTreatedAsIncompatible_stopsLoudly() throws Exception {
        // Dex(P4) Take9 NG-36是正で要求された「DEFAULTなし」ケース。COLUMN_DEFAULTはNULLになり、
        // 文字列'0'と一致しないため非互換として検出される。
        withIsolatedSchema(schema -> {
            execute(schema, "CREATE TABLE projects (id INT PRIMARY KEY AUTO_INCREMENT, " +
                    "edit_version INT NOT NULL)");
            execute(schema, "INSERT INTO projects (id, edit_version) VALUES (1, 4)");

            SQLException ex = assertThrows(SQLException.class, () -> runEditVersionMigrationBlock(schema));
            assertTrue(ex.getMessage().contains("Duplicate column"), ex.getMessage());

            query(schema, "SELECT edit_version FROM projects WHERE id = 1", rs -> {
                assertTrue(rs.next());
                assertEquals(4, rs.getInt("edit_version"));
            });
        });
    }

    @Test
    void existingColumnAllowingNull_isTreatedAsIncompatible_stopsLoudly() throws Exception {
        // Dex(P4) Take9 NG-36是正で要求された「NULL許容」ケース。
        withIsolatedSchema(schema -> {
            execute(schema, "CREATE TABLE projects (id INT PRIMARY KEY AUTO_INCREMENT, " +
                    "edit_version INT NULL DEFAULT 0)");
            execute(schema, "INSERT INTO projects (id, edit_version) VALUES (1, 2)");

            SQLException ex = assertThrows(SQLException.class, () -> runEditVersionMigrationBlock(schema));
            assertTrue(ex.getMessage().contains("Duplicate column"), ex.getMessage());

            query(schema, "SELECT edit_version FROM projects WHERE id = 1", rs -> {
                assertTrue(rs.next());
                assertEquals(2, rs.getInt("edit_version"));
            });
        });
    }

    @Test
    void definitionMatchesButExistingValueIsNegative_isTreatedAsIncompatible_stopsLoudly() throws Exception {
        // Dex(P4) Take9 NG-36是正: 定義(型/NULL許可/DEFAULT)が期待どおりでも、既存行の値に負数が
        // 混在していれば「定義一致だけでは値の健全性を保証しない」として非互換扱いし、安全停止する。
        withIsolatedSchema(schema -> {
            execute(schema, "CREATE TABLE projects (id INT PRIMARY KEY AUTO_INCREMENT, " +
                    "edit_version INT NOT NULL DEFAULT 0)");
            execute(schema, "INSERT INTO projects (id, edit_version) VALUES (1, 3)");
            execute(schema, "INSERT INTO projects (id, edit_version) VALUES (2, -1)");

            SQLException ex = assertThrows(SQLException.class, () -> runEditVersionMigrationBlock(schema));
            assertTrue(ex.getMessage().contains("Duplicate column"), ex.getMessage());

            query(schema, "SELECT edit_version FROM projects WHERE id = 2", rs -> {
                assertTrue(rs.next());
                assertEquals(-1, rs.getInt("edit_version"), "非互換検出時は既存値(負数含む)を変更してはならない");
            });
        });
    }

    // ===== ヘルパー =====

    private interface SchemaTest {
        void run(String schema) throws Exception;
    }

    private void withIsolatedSchema(SchemaTest test) throws Exception {
        String schema = "ng29_isolated_" + System.nanoTime();
        execute(null, "CREATE DATABASE " + schema);
        try {
            test.run(schema);
        } finally {
            execute(null, "DROP DATABASE IF EXISTS " + schema);
        }
    }

    /**
     * HikariCPはコネクションを返却時に自動でUSEを元へ戻さないため、ここでUSEした接続を
     * そのままプールへ返すと、使い捨てスキーマをDROPした後に他のテスト（本番/通常テストの
     * budget_testを使う側）がその接続を再利用して「No database selected」で失敗し得る
     * （実際にこの不具合で既存テストを壊した）。必ず元のカタログへ明示的に戻してから返却する。
     */
    private void withConnection(String schemaOrNull, ConnectionAction action) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            String originalCatalog = conn.getCatalog();
            try {
                if (schemaOrNull != null) {
                    conn.setCatalog(schemaOrNull);
                }
                action.run(conn);
            } finally {
                conn.setCatalog(originalCatalog);
            }
        }
    }

    private interface ConnectionAction {
        void run(Connection conn) throws SQLException;
    }

    private void execute(String schemaOrNull, String sql) throws SQLException {
        withConnection(schemaOrNull, conn -> {
            try (Statement st = conn.createStatement()) {
                st.execute(sql);
            }
        });
    }

    private void query(String schema, String sql, ResultSetAction assertion) throws SQLException {
        withConnection(schema, conn -> {
            try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
                assertion.run(rs);
            }
        });
    }

    private interface ResultSetAction {
        void run(ResultSet rs) throws SQLException;
    }

    /** schema.sqlの実ファイルからNG29-EDIT-VERSION-BLOCK-START/END間のSQL文をそのまま抽出して実行する。 */
    private void runEditVersionMigrationBlock(String schema) throws Exception {
        List<String> statements = extractEditVersionBlockStatements();
        withConnection(schema, conn -> {
            try (Statement st = conn.createStatement()) {
                for (String sql : statements) {
                    st.execute(sql);
                }
            }
        });
    }

    private List<String> extractEditVersionBlockStatements() throws Exception {
        ClassPathResource resource = new ClassPathResource("schema.sql");
        String content = new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        int start = content.indexOf("NG29-EDIT-VERSION-BLOCK-START");
        int end = content.indexOf("NG29-EDIT-VERSION-BLOCK-END");
        assertTrue(start >= 0 && end > start, "schema.sqlにNG29-EDIT-VERSION-BLOCK-START/ENDマーカーが見つからない");
        String block = content.substring(content.indexOf('\n', start) + 1, end);

        List<String> statements = new ArrayList<>();
        for (String raw : block.split(";")) {
            String stmt = raw.trim();
            if (stmt.isEmpty()) continue;
            // 行頭コメント(--)を取り除きつつ、文自体は複数行のまま保持する。チャンク先頭が
            // たまたまコメント行で、その後に本物のSQLが続く場合も、先頭行だけを見て
            // チャンク全体を捨ててはならない（1行目がコメントの文を誤って消してしまうバグを是正）。
            StringBuilder cleaned = new StringBuilder();
            for (String line : stmt.split("\n")) {
                String l = line.trim();
                if (l.startsWith("--") || l.isEmpty()) continue;
                cleaned.append(l).append('\n');
            }
            String finalStmt = cleaned.toString().trim();
            if (!finalStmt.isEmpty()) statements.add(finalStmt);
        }
        return statements;
    }
}
