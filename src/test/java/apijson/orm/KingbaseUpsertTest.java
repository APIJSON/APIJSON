package apijson.orm;

import apijson.JSON;
import apijson.JSONParser;
import apijson.RequestMethod;
import java.sql.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import static org.junit.Assert.*;

@RunWith(Parameterized.class)
public class KingbaseUpsertTest {
    private static final String TABLE = "kb_review_upsert";
    private final String mode;
    private Object previous;
    private JSONParser<? extends Map<String, Object>, ? extends List<Object>> previousParser;

    @Parameterized.Parameters(name = "{0}")
    public static List<String> modes() {
        return Arrays.asList("KINGBASE_MYSQL", "KINGBASE_ORACLE", "KINGBASE_SQLSERVER");
    }

    public KingbaseUpsertTest(String mode) {
        this.mode = mode;
    }

    @Before public void configureTable() {
        previousParser = JSON.DEFAULT_JSON_PARSER;
        KingbaseCompatibilityTest.installJsonParser();
        String assignment = mysql() ? "v = VALUES(v)" : "v = excluded.v";
        previous = AbstractSQLConfig.UPSERT_TABLE_MAP.put(TABLE,
                Collections.singletonMap(mode, Collections.singletonMap("code", assignment)));
    }

    @After public void restoreTable() {
        JSON.DEFAULT_JSON_PARSER = previousParser;
        if (previous == null) AbstractSQLConfig.UPSERT_TABLE_MAP.remove(TABLE);
        else AbstractSQLConfig.UPSERT_TABLE_MAP.put(TABLE, previous);
    }

    private boolean mysql() {
        return SQLConfig.DATABASE_KINGBASE_MYSQL.equals(mode);
    }

    private SQLConfig<Long, Map<String, Object>, List<Object>> post(int id, int value) throws Exception {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("@database", SQLConfig.DATABASE_KINGBASE_AUTO);
        request.put("id", id);
        request.put("code", 42);
        request.put("v", value);
        SQLConfig<Long, Map<String, Object>, List<Object>> config = AbstractSQLConfig.newSQLConfig(
                RequestMethod.POST, TABLE, null, request, null, false, new KingbaseCompatibilityTest().callback(mode));
        config.setSchema("");
        return config;
    }

    @Test public void configuredConflictKeyAndParameters() throws Exception {
        SQLConfig<Long, Map<String, Object>, List<Object>> config = post(7, 10);
        String sql = config.gainSQL(true);
        assertTrue(sql, sql.endsWith(mysql() ? " ON DUPLICATE KEY UPDATE v = VALUES(v)"
                : " ON CONFLICT(\"code\") DO UPDATE SET v = excluded.v"));
        assertEquals(Arrays.asList(7, 42, 10), config.getPreparedValueList());
        AbstractSQLConfig.UPSERT_TABLE_MAP.put(TABLE, "v = 9");
        sql = post(7, 10).gainSQL(true);
        assertTrue(sql, sql.endsWith(mysql() ? " ON DUPLICATE KEY UPDATE v = 9"
                : " ON CONFLICT(\"id\") DO UPDATE SET v = 9"));
    }

    @Test public void conflictUpdatesOnlyConfiguredColumn() throws Exception {
        String url = System.getenv(mode + "_URL");
        Assume.assumeTrue("Set " + mode + "_URL for the live UPSERT test", url != null && !url.trim().isEmpty());
        try (Connection connection = DriverManager.getConnection(url, credential("USERNAME"), credential("PASSWORD"))) {
            assertEquals(mode, new KingbaseModeResolver().detect(connection));
            connection.setAutoCommit(false);
            try (Statement statement = connection.createStatement()) {
                statement.execute("CREATE TEMPORARY TABLE " + TABLE + " (id INT PRIMARY KEY, code INT UNIQUE, v INT)");
                execute(connection, post(7, 10));
                execute(connection, post(8, 20));
                try (ResultSet rows = statement.executeQuery("SELECT id, code, v FROM " + TABLE)) {
                    assertTrue(rows.next());
                    assertEquals(7, rows.getInt(1));
                    assertEquals(42, rows.getInt(2));
                    assertEquals(20, rows.getInt(3));
                    assertFalse(rows.next());
                }
            } finally {
                connection.rollback();
            }
        }
    }

    private String credential(String key) {
        String value = System.getenv(mode + "_" + key);
        return value == null ? System.getenv("KINGBASE_" + key) : value;
    }

    private void execute(Connection connection, SQLConfig<Long, Map<String, Object>, List<Object>> config)
            throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(config.gainSQL(true))) {
            int index = 1;
            for (Object value : config.getPreparedValueList()) statement.setObject(index++, value);
            assertTrue(statement.executeUpdate() > 0);
        }
    }
}
