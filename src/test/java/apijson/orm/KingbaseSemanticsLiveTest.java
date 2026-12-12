package apijson.orm;

import apijson.JSON;
import apijson.JSONParser;
import java.sql.*;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

/** 可选的真库测试。列注释用例在事务内创建模式和表，结束时回滚。 */
public class KingbaseSemanticsLiveTest {
	static Connection connect(String prefix) throws SQLException {
		String url = System.getenv(prefix + "_URL");
		assumeTrue(
				"Set " + prefix + "_URL to run server contracts",
				url != null && !url.trim().isEmpty());
		String username = System.getenv(prefix + "_USERNAME");
		String password = System.getenv(prefix + "_PASSWORD");
		if (prefix.startsWith("KINGBASE")) {
			if (username == null) username = System.getenv("KINGBASE_USERNAME");
			if (password == null) password = System.getenv("KINGBASE_PASSWORD");
		}
		if (username == null || password == null)
			throw new IllegalArgumentException("Missing credentials for " + prefix);
		Connection connection = DriverManager.getConnection(url, username, password);
		try {
			if (prefix.startsWith("KINGBASE")) {
				assertEquals(prefix, new KingbaseModeResolver().detect(connection));
			}
			return connection;
		} catch (Exception | AssertionError e) {
			connection.close();
			throw e;
		}
	}

	@Test
	public void oracleColumnCommentFilterReturnsMatchingNames() throws Exception {
		checkColumnComments("KINGBASE_ORACLE");
	}

	@Test
	public void sqlServerColumnCommentFilterReturnsMatchingNames() throws Exception {
		checkColumnComments("KINGBASE_SQLSERVER");
	}

	private void checkColumnComments(String mode) throws Exception {
		String schema = "kb_comment_" + UUID.randomUUID().toString().replace("-", "");
		String other = schema + "_b";
		// 在两个模式中创建同名表，并给不同的列加注释，检查查询是否取到了其他模式的注释。
		String table = "ReviewColumns";
		try (Connection connection = connect(mode)) {
			connection.setAutoCommit(false);
			JSONParser<? extends Map<String, Object>, ? extends List<Object>> previousParser = JSON.DEFAULT_JSON_PARSER;
			try (Statement ddl = connection.createStatement()) {
				KingbaseCompatibilityTest.installJsonParser();
				for (String namespace : Arrays.asList(schema, other)) {
					String relation = "\"" + namespace + "\".\"" + table + "\"";
					ddl.execute("CREATE SCHEMA \"" + namespace + "\"");
					ddl.execute("CREATE TABLE " + relation + " (\"a\" INT, \"b\" INT, \"c\" INT)");
					ddl.execute("COMMENT ON COLUMN " + relation + ".\"a\" IS 'ab'");
					String commented = namespace.equals(schema) ? "b" : "c";
					ddl.execute("COMMENT ON COLUMN " + relation + ".\"" + commented + "\" IS 'abcd'");
				}
				assertEquals(Arrays.asList("a", "b", "c"), columnNames(connection, mode, schema, table, null, null));
				assertEquals(Collections.singletonList("b"), columnNames(connection, mode, schema, table, 2, null));
				assertEquals(Collections.emptyList(), columnNames(connection, mode, schema, table, 4, null));
				assertEquals(Collections.emptyList(), columnNames(connection, mode, schema, table, 2, "a"));
				assertEquals(Collections.singletonList("c"), columnNames(connection, mode, other, table, 2, "c"));
			} finally {
				JSON.DEFAULT_JSON_PARSER = previousParser;
				connection.rollback();
			}
		}
	}

	private List<String> columnNames(Connection connection, String mode, String schema, String table,
			Integer threshold, String column) throws Exception {
		Map<String, Object> request = new LinkedHashMap<>();
		request.put("@database", SQLConfig.DATABASE_KINGBASE_AUTO);
		request.put("@column", "column_name");
		request.put("@order", "ordinal_position+");
		request.put("table_schema", schema);
		request.put("table_name", table);
		if (threshold != null) request.put("column_comment[>", threshold);
		if (column != null) request.put("column_name", column);
		SQLConfig<Long, Map<String, Object>, List<Object>> config = AbstractSQLConfig.newSQLConfig(
				apijson.RequestMethod.GET, "Column", null, request, null, false,
				new KingbaseCompatibilityTest().callback(mode));
		List<String> names = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement(config.gainSQL(true))) {
			int index = 1;
			for (Object value : config.getPreparedValueList()) statement.setObject(index++, value);
			try (ResultSet rows = statement.executeQuery()) {
				while (rows.next()) names.add(rows.getString(1));
			}
		}
		return names;
	}

	private Object scalar(Connection connection, String sql, List<Object> arguments)
			throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setQueryTimeout(10);
			for (int i = 0; i < arguments.size(); i++) statement.setObject(i + 1, arguments.get(i));
			try (ResultSet result = statement.executeQuery()) {
				assertTrue(result.next());
				Object value = result.getObject(1);
				assertFalse(result.next());
				return value;
			}
		}
	}

	@Test
	public void kingbaseMysqlJsonAndAliasPaginationMatchExpectedValues() throws Exception {
		try (Connection connection = connect("KINGBASE_MYSQL")) {
			String[] documents = {
				"[]", "[1,2]", "{}", "{\"a\":1,\"b\":2}", "123", "\"abc\"", "true", "null", null
			};
			Integer[] lengths = {0, 2, 0, 2, 1, 1, 1, 1, null};
			for (int i = 0; i < documents.length; i++) {
				Object length =
						scalar(
								connection,
								"SELECT json_length(CAST(? AS JSON))",
								Collections.<Object>singletonList(documents[i]));
				assertEquals(
						documents[i],
						lengths[i],
						length == null ? null : ((Number) length).intValue());
			}
			assertEquals(
					2,
					((Number)
									scalar(
											connection,
											"SELECT json_length(CAST(? AS JSON), ?)",
											Arrays.<Object>asList("{\"items\":[1,2]}", "$.items")))
							.intValue());
			assertNull(
					scalar(
							connection,
							"SELECT json_length(CAST(? AS JSON), ?)",
							Arrays.<Object>asList("{}", "$.missing")));

			AbstractSQLConfig<Long, Map<String, Object>, List<Object>> c =
					KingbaseSemanticsRegressionTest.config("KINGBASE_MYSQL");
			c.setColumn(Collections.singletonList("id:n"));
			c.setCount(1);
			c.setPage(1);
			c.setOrder("id+");
			c.setHaving(Collections.<String, Object>singletonMap("h", "n>1"));
			String sql =
					c.gainSQL(true)
							.replace(
									c.gainTablePath(),
									"(SELECT 1 AS id UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4) AS fixture");
			assertEquals(
					3, ((Number) scalar(connection, sql, c.getPreparedValueList())).intValue());
		}
	}

	@Test
	public void kingbaseOracleJsonLengthHavingFiltersTheSourceColumnOfAnAlias() throws Exception {
		try (Connection connection = connect("KINGBASE_ORACLE")) {
			connection.setReadOnly(true);
			AbstractSQLConfig<Long, Map<String, Object>, List<Object>> c =
					KingbaseSemanticsRegressionTest.config("KINGBASE_ORACLE");
			c.setColumn(Arrays.asList("id", "pictureList:photos"));
			c.setHaving(Collections.<String, Object>singletonMap("h", "json_length(photos)>0"));
			c.setOrder("id+").setCount(1);

			for (boolean hasPhysicalPhotos : new boolean[] {false, true}) {
				// When present, the physical "photos" column would select the opposite row.
				String fixture = "(SELECT 1 AS \"id\", CAST('[]' AS varchar(30)) AS \"pictureList\""
						+ (hasPhysicalPhotos ? ", CAST('[9]' AS varchar(30)) AS \"photos\"" : "")
						+ " UNION ALL SELECT 2, '[1]'" + (hasPhysicalPhotos ? ", '[]'" : "") + ") fixture";
				String sql = c.gainSQL(true).replace(c.gainTablePath(), fixture);
				assertEquals(sql, 2, ((Number) scalar(connection, sql, c.getPreparedValueList())).intValue());
			}
		}
	}

	private void assertDateFormat(Connection connection, String database) throws Exception {
		AbstractSQLConfig<Long, Map<String, Object>, List<Object>> c =
				KingbaseSemanticsRegressionTest.config(database);
		c.setPrepared(true);
		c.setPreparedValueList(new ArrayList<>());
		String expression =
				c.parseSQLExpression(
						"@column", "date_format(created,'%Y-%m-%dT%H:%i:%s.%f %%')", false, false);
		String sql =
				"SELECT "
						+ expression
						+ " FROM (SELECT CAST('2026-01-02 03:04:05.123456' AS datetime2(6)) AS created) AS fixture";
		assertEquals(
				"2026-01-02T03:04:05.123456 %", scalar(connection, sql, c.getPreparedValueList()));
	}

	@Test
	public void kingbaseSqlServerRetainsDateFormatFractions() throws Exception {
		try (Connection connection = connect("KINGBASE_SQLSERVER")) {
			assertDateFormat(connection, "KINGBASE_SQLSERVER");
		}
	}

	@Test
	public void kingbaseSqlServerJsonLengthUsesSameSemanticsInProjectionAndCondition() throws Exception {
		try (Connection connection = connect("KINGBASE_SQLSERVER")) {
			AbstractSQLConfig<Long, Map<String, Object>, List<Object>> c =
					KingbaseSemanticsRegressionTest.config("KINGBASE_SQLSERVER");
			c.setPrepared(true);
			String[] documents = {"[]", "{}", "[1,2,3]", "{\"a\":1,\"b\":[]}", "42", "null", null};
			Integer[] lengths = {0, 0, 3, 2, 1, 1, null};
			for (int i = 0; i < documents.length; i++) {
				String input = " FROM (SELECT CAST(? AS VARCHAR(128)) AS \"doc\") AS fixture";
				String expression = c.parseSQLExpression("@column", "json_length(doc)", false, false);
				List<Object> params = Collections.<Object>singletonList(documents[i]);
				assertEquals(documents[i], lengths[i], scalar(connection, "SELECT " + expression + input, params));
				assertEquals(documents[i], lengths[i], scalar(connection, "SELECT " + c.gainKey("doc{") + input, params));
			}
			c.setPreparedValueList(new ArrayList<>());
			String bound = c.parseSQLExpression("@column", "json_length('[1,2]')", false, false);
			assertEquals(Collections.singletonList("[1,2]"), c.getPreparedValueList());
			assertEquals(2, scalar(connection, "SELECT " + bound, c.getPreparedValueList()));
		}
	}

	@Test
	public void kingbaseSqlServerRegexPreservesCaseAndNull() throws Exception {
		try (Connection connection = connect("KINGBASE_SQLSERVER")) {
			AbstractSQLConfig<Long, Map<String, Object>, List<Object>> c =
					KingbaseSemanticsRegressionTest.config("KINGBASE_SQLSERVER");
			for (boolean ignoreCase : Arrays.asList(false, true)) {
				c.setPrepared(true);
				c.setPreparedValueList(new ArrayList<>());
				String expression = c.gainRegExpString("name", "name", "a", ignoreCase);
				String sql = "SELECT " + expression + " FROM (SELECT CAST(? AS VARCHAR(16)) AS \"name\") AS fixture";
				for (String target : Arrays.asList("a", "A", "b", null)) {
					List<Object> params = new ArrayList<>(c.getPreparedValueList());
					params.add(target);
					Boolean expected = target == null ? null : "a".equals(target) || (ignoreCase && "A".equals(target));
					assertEquals(target, expected, scalar(connection, sql, params));
				}
			}
		}
	}
}
