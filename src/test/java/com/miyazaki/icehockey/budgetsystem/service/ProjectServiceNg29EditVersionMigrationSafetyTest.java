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
 * Dex(P4) Take6 NG-29是正: schema.sqlのedit_version列マイグレーション（NG29-EDIT-VERSION-BLOCK-START/END
 * マーカー間）が、実MySQLに対して「列がなければADD」「期待どおりの既存列ならDDLなしで成功」
 * 「非互換な既存列は値・定義を一切変更せず明示的に起動停止する」の3通りで実際に動くことを、
 * 本番・通常テストのDBとは別の使い捨てスキーマで検証する（本番/通常テストのprojectsテーブルには
 * 一切触れない）。schema.sqlの文字列をテストへ複製せず、classpathの実ファイルから対象範囲を
 * そのまま読み込んで実行するため、schema.sql側の変更と乖離しない。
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
