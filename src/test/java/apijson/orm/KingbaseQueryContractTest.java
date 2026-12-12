package apijson.orm;

import apijson.JSON;
import apijson.JSONParser;
import java.sql.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import static org.junit.Assert.*;

@RunWith(Parameterized.class)
public class KingbaseQueryContractTest {
    private static final String TABLE = "kb_query_contract";
    private static JSONParser<? extends Map<String, Object>, ? extends List<Object>> previousParser;
    private final String mode;
    private final AbstractSQLExecutor<Long, Map<String, Object>, List<Object>> executor =
            new AbstractSQLExecutor<Long, Map<String, Object>, List<Object>>() {};

    public KingbaseQueryContractTest(String mode) {
        this.mode = mode;
    }

    @Parameterized.Parameters(name = "{0}")
    public static List<String> modes() {
        return Arrays.asList("KINGBASE_MYSQL", "KINGBASE_ORACLE", "KINGBASE_SQLSERVER");
    }

    @BeforeClass
    public static void parser() {
        previousParser = JSON.DEFAULT_JSON_PARSER;
        KingbaseCompatibilityTest.installJsonParser();
    }

    @AfterClass
    public static void restoreParser() {
        JSON.DEFAULT_JSON_PARSER = previousParser;
        previousParser = null;
    }

    private AbstractSQLConfig<Long, Map<String, Object>, List<Object>> select(String... columns) {
        AbstractSQLConfig<Long, Map<String, Object>, List<Object>> c = KingbaseSemanticsRegressionTest.config(mode);
        c.setSchema("");
        c.setTable(TABLE);
        c.setColumn(Arrays.asList(columns));
        return c;
    }

    private AbstractSQLConfig<Long, Map<String, Object>, List<Object>> page(int page) {
        AbstractSQLConfig<Long, Map<String, Object>, List<Object>> c = select("id:rid");
        c.setOrder("bucket+,id+");
        c.setCount(2);
        c.setPage(page);
        return c;
    }

    private AbstractSQLConfig<Long, Map<String, Object>, List<Object>> counts(boolean grouped, boolean having) {
        AbstractSQLConfig<Long, Map<String, Object>, List<Object>> c = grouped
                ? select("bucket", "count(*):total", "count(score):present")
                : select("count(*):total", "count(score):present");
        if (grouped) {
            c.setGroup("bucket");
            c.setOrder("bucket+");
        }
        if (having) {
            c.setHaving(Collections.<String, Object>singletonMap("h", "count(score)>1"));
        }
        return c;
    }

    @Test
    public void sqlIncludesStableOrderingAndAggregatePredicates() throws Exception {
        String sql = page(1).gainSQL(true);
        String q = select().getQuote();
        assertTrue(sql, sql.contains("ORDER BY " + q + "bucket" + q));
        assertTrue(sql, sql.indexOf(q + "id" + q, sql.indexOf("ORDER BY")) > sql.indexOf("ORDER BY"));
        sql = counts(true, true).gainSQL(true);
        assertTrue(sql, sql.contains("GROUP BY"));
        assertTrue(sql, sql.contains("HAVING"));
        assertTrue(sql, sql.contains("count(" + q + "score" + q + ")"));
    }

    private List<Map<String, Object>> rows(Connection db, AbstractSQLConfig<Long, Map<String, Object>, List<Object>> c)
            throws Exception {
        List<Map<String, Object>> result = new ArrayList<>();
        try (PreparedStatement ps = db.prepareStatement(c.gainSQL(true))) {
            ps.setQueryTimeout(15);
            int index = 0;
            for (Object value : c.getPreparedValueList()) {
                executor.setArgument(c, ps, index++, value);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int i = 1; i <= rs.getMetaData().getColumnCount(); i++) {
                        executor.onPutColumn(c, rs, rs.getMetaData(), result.size(), row, i, null, null, null);
                    }
                    result.add(row);
                }
            }
        }
        return result;
    }

    @Test
    public void databaseReturnsExpectedPagesCountsAliasesAndNulls() throws Exception {
        try (Connection db = KingbaseSemanticsLiveTest.connect(mode)) {
            db.setAutoCommit(false);
            try (Statement ddl = db.createStatement()) {
                ddl.execute("CREATE TEMPORARY TABLE " + TABLE + " (id INT PRIMARY KEY, bucket INT, score INT)");
                // 乱序插入，让相同的排序值跨过第一页边界，验证按 id 再排序后的分页结果。
                for (String tuple : Arrays.asList("(4,20,NULL)", "(2,10,7)", "(5,20,7)", "(1,10,7)", "(3,10,NULL)")) {
                    ddl.executeUpdate("INSERT INTO " + TABLE + " VALUES " + tuple);
                }
                assertPagesAndProjection(db);
                assertGroupedCounts(db);
                assertNullFilteringAndProjection(db);
            } finally {
                db.rollback();
            }
        }
    }

    private void assertPagesAndProjection(Connection db) throws Exception {
        List<List<Integer>> expected = Arrays.asList(Arrays.asList(1, 2), Arrays.asList(3, 4),
                Collections.singletonList(5), Collections.<Integer>emptyList());
        for (int p = 0; p < expected.size(); p++) {
            List<Integer> ids = new ArrayList<>();
            for (Map<String, Object> row : rows(db, page(p))) {
                assertEquals(mode + " page " + p + " fields", Collections.singleton("rid"), row.keySet());
                ids.add(((Number) row.get("rid")).intValue());
            }
            assertEquals(mode + " page " + p, expected.get(p), ids);
        }
    }

    private void assertGroupedCounts(Connection db) throws Exception {
        List<Map<String, Object>> all = rows(db, counts(false, false));
        assertEquals(1, all.size());
        assertCounts(all.get(0), 5, 3);
        List<Map<String, Object>> groups = rows(db, counts(true, false));
        assertEquals(mode + " group count", 2, groups.size());
        assertEquals(10, ((Number) groups.get(0).get("bucket")).intValue());
        assertCounts(groups.get(0), 3, 2);
        assertEquals(20, ((Number) groups.get(1).get("bucket")).intValue());
        assertCounts(groups.get(1), 2, 1);
        assertEquals(Collections.singletonList(groups.get(0)), rows(db, counts(true, true)));
    }

    private void assertNullFilteringAndProjection(Connection db) throws Exception {
        AbstractSQLConfig<Long, Map<String, Object>, List<Object>> nulls = select("id");
        nulls.putWhere("score{}", "=null", false);
        nulls.setOrder("id+");
        List<Integer> nullIds = new ArrayList<>();
        for (Map<String, Object> item : rows(db, nulls)) {
            nullIds.add(((Number) item.get("id")).intValue());
        }
        assertEquals(mode + " rows with NULL score", Arrays.asList(3, 4), nullIds);
        AbstractSQLConfig<Long, Map<String, Object>, List<Object>> one = select("id:rid", "score");
        one.putWhere("id", 3, false);
        List<Map<String, Object>> projected = rows(db, one);
        assertEquals(1, projected.size());
        Map<String, Object> row = projected.get(0);
        assertEquals(3, ((Number) row.get("rid")).intValue());
        assertEquals(AbstractSQLExecutor.ENABLE_OUTPUT_NULL_COLUMN, row.containsKey("score"));
        assertNull(row.get("score"));
        assertFalse(row.containsKey("bucket"));
    }

    private void assertCounts(Map<String, Object> row, int total, int present) {
        assertEquals(total, new java.math.BigDecimal(row.get("total").toString()).intValueExact());
        assertEquals(present, new java.math.BigDecimal(row.get("present").toString()).intValueExact());
    }
}
