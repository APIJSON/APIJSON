package apijson.orm;

import apijson.JSON;
import apijson.JSONParser;
import apijson.RequestMethod;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * Regression tests for issue #822: SQL Server regular expression matching.
 *
 * SQL Server does not support MySQL's {@code REGEXP} operator. Native
 * {@code REGEXP_LIKE(string_expression, pattern_expression, flags)} requires
 * SQL Server 2025 (version 17.0+, database compatibility level 170).
 * Older SQL Server versions must fail fast with an explicit error suggesting
 * {@code key$} ({@code LIKE}) instead of emitting invalid {@code REGEXP} SQL.
 */
public class AbstractSQLConfigSQLServerRegExpTest {
	private static JSONParser<? extends Map<String, Object>, ? extends List<Object>> previousJSONParser;

	@BeforeClass
	public static void installJSONParser() {
		previousJSONParser = JSON.DEFAULT_JSON_PARSER;
		JSON.DEFAULT_JSON_PARSER = new JSONParser<Map<String, Object>, List<Object>>() {
			@Override
			public Map<String, Object> createJSONObject() {
				return new LinkedHashMap<>();
			}

			@Override
			public List<Object> createJSONArray() {
				return new ArrayList<>();
			}

			@Override
			public Object parse(Object json) {
				return json;
			}

			@Override
			@SuppressWarnings("unchecked")
			public Map<String, Object> parseObject(Object json) {
				return (Map<String, Object>) json;
			}

			@Override
			public <T> T parseObject(Object json, Class<T> clazz) {
				return clazz.cast(json);
			}

			@Override
			@SuppressWarnings("unchecked")
			public List<Object> parseArray(Object json) {
				return (List<Object>) json;
			}

			@Override
			@SuppressWarnings("unchecked")
			public <T> List<T> parseArray(Object json, Class<T> clazz) {
				return (List<T>) json;
			}

			@Override
			public String toJSONString(Object obj, boolean format) {
				return String.valueOf(obj);
			}
		};
	}

	@AfterClass
	public static void restoreJSONParser() {
		JSON.DEFAULT_JSON_PARSER = previousJSONParser;
	}

	@Test
	public void sqlServer2025GeneratesRegexpLikeForWhereFilters() throws Exception {
		for (String version : Arrays.asList("2025", "2025.0", "17.0", "17.0.1000.7", "17.0-RC1", "18.0", "99.0", "170", "180")) {
			TestSQLConfig caseSensitive = buildWhereConfig(SQLConfig.DATABASE_SQLSERVER, version, "name~", "^[0-9]+$");
			String sqlCase = caseSensitive.gainSQL(true);
			assertTrue(version + ": " + sqlCase, sqlCase.contains("regexp_like(\"name\", ?, 'c')"));
			assertFalse(version + ": " + sqlCase, sqlCase.contains(" REGEXP "));
			assertEquals(Collections.singletonList("^[0-9]+$"), caseSensitive.getPreparedValueList());

			String unprepared = caseSensitive.gainSQL(false);
			assertTrue(version + ": " + unprepared, unprepared.contains("regexp_like(\"name\", '^[0-9]+$', 'c')"));

			TestSQLConfig ignoreCase = buildWhereConfig(SQLConfig.DATABASE_SQLSERVER, version, "name*~", "^[a-z]+$");
			String sqlIgnore = ignoreCase.gainSQL(true);
			assertTrue(version + ": " + sqlIgnore, sqlIgnore.contains("regexp_like(\"name\", ?, 'i')"));
			assertEquals(Collections.singletonList("^[a-z]+$"), ignoreCase.getPreparedValueList());
			String unpreparedIgnore = ignoreCase.gainSQL(false);
			assertTrue(version + ": " + unpreparedIgnore, unpreparedIgnore.contains("regexp_like(\"name\", '^[a-z]+$', 'i')"));

			TestSQLConfig negated = buildWhereConfig(SQLConfig.DATABASE_SQLSERVER, version, "name!~", "^[0-9]+$");
			String sqlNegated = negated.gainSQL(true);
			assertTrue(version + ": " + sqlNegated, sqlNegated.contains("NOT (regexp_like(\"name\", ?, 'c'))"));
			assertEquals(Collections.singletonList("^[0-9]+$"), negated.getPreparedValueList());
			String unpreparedNegated = negated.gainSQL(false);
			assertTrue(version + ": " + unpreparedNegated, unpreparedNegated.contains("NOT (regexp_like(\"name\", '^[0-9]+$', 'c'))"));

			TestSQLConfig negatedIgnore = buildWhereConfig(SQLConfig.DATABASE_SQLSERVER, version, "name!*~", "^[a-z]+$");
			String sqlNegatedIgnore = negatedIgnore.gainSQL(true);
			assertTrue(version + ": " + sqlNegatedIgnore, sqlNegatedIgnore.contains("NOT (regexp_like(\"name\", ?, 'i'))"));
			assertEquals(Collections.singletonList("^[a-z]+$"), negatedIgnore.getPreparedValueList());

			TestSQLConfig multiAnd = buildWhereConfig(
					SQLConfig.DATABASE_SQLSERVER, version, "name&~", Arrays.asList("^A", "Z$"));
			String sqlMultiAnd = multiAnd.gainSQL(true);
			assertTrue(
					version + ": " + sqlMultiAnd,
					sqlMultiAnd.contains("regexp_like(\"name\", ?, 'c') AND regexp_like(\"name\", ?, 'c')"));
			assertEquals(Arrays.asList("^A", "Z$"), multiAnd.getPreparedValueList());

			TestSQLConfig multiOr = buildWhereConfig(
					SQLConfig.DATABASE_SQLSERVER, version, "name|~", Arrays.asList("^A", "^B"));
			String sqlMultiOr = multiOr.gainSQL(true);
			assertTrue(
					version + ": " + sqlMultiOr,
					sqlMultiOr.contains("regexp_like(\"name\", ?, 'c') OR regexp_like(\"name\", ?, 'c')"));
			assertEquals(Arrays.asList("^A", "^B"), multiOr.getPreparedValueList());

			TestSQLConfig negatedMulti = buildWhereConfig(
					SQLConfig.DATABASE_SQLSERVER, version, "name!~", Arrays.asList("^A", "^B"));
			String sqlNegatedMulti = negatedMulti.gainSQL(true);
			assertTrue(
					version + ": " + sqlNegatedMulti,
					sqlNegatedMulti.contains("NOT (regexp_like(\"name\", ?, 'c') OR regexp_like(\"name\", ?, 'c'))"));
			assertEquals(Arrays.asList("^A", "^B"), negatedMulti.getPreparedValueList());
		}
	}

	@Test
	public void sqlServer2025GeneratesRegexpLikeForJoinOn() {
		for (String version : Arrays.asList("2025", "17.0")) {
			TestSQLConfig config = new TestSQLConfig(SQLConfig.DATABASE_SQLSERVER, version);
			assertEquals(
					" ON regexp_like(\"Comment\".\"pattern\", \"User\".\"name\", 'c')",
					config.regexJoin("~", false));
			assertEquals(
					" ON regexp_like(\"Comment\".\"pattern\", \"User\".\"name\", 'i')",
					config.regexJoin("*~", false));
			assertEquals(
					" ON NOT regexp_like(\"Comment\".\"pattern\", \"User\".\"name\", 'c')",
					config.regexJoin("~", true));
			assertEquals(
					" ON NOT regexp_like(\"Comment\".\"pattern\", \"User\".\"name\", 'i')",
					config.regexJoin("*~", true));
		}
	}

	@Test
	public void olderAndUnspecifiedSqlServerVersionsThrowClearError() throws Exception {
		List<String> unsupportedVersions = Arrays.asList(
				"2024", "2022", "2019", "2016", "2012",
				"16.9", "16.0", "16.0.4150", "15.0", "13.0", "11.2",
				"169", "160", "150", "100", "-17",
				"", null, "SqlServer2022");

		for (String version : unsupportedVersions) {
			TestSQLConfig whereConfig = buildWhereConfig(SQLConfig.DATABASE_SQLSERVER, version, "name~", "^[0-9]+$");
			UnsupportedOperationException whereErr = assertThrows(
					"Expected UnsupportedOperationException for version=" + version,
					UnsupportedOperationException.class,
					() -> whereConfig.gainSQL(true));
			assertUnsupportedMessage(version, whereErr.getMessage());
			assertTrue("Prepared values must not be polluted on error", whereConfig.getPreparedValueList().isEmpty());

			TestSQLConfig ignoreCaseConfig = buildWhereConfig(SQLConfig.DATABASE_SQLSERVER, version, "name*~", "^[a-z]+$");
			UnsupportedOperationException ignoreErr = assertThrows(
					"Expected UnsupportedOperationException for ignoreCase version=" + version,
					UnsupportedOperationException.class,
					() -> ignoreCaseConfig.gainSQL(true));
			assertUnsupportedMessage(version, ignoreErr.getMessage());

			TestSQLConfig directConfig = new TestSQLConfig(SQLConfig.DATABASE_SQLSERVER, version);
			UnsupportedOperationException directErr = assertThrows(
					"Expected UnsupportedOperationException for direct call version=" + version,
					UnsupportedOperationException.class,
					() -> directConfig.gainRegExpString("name~", "name", "^[0-9]+$", false));
			assertUnsupportedMessage(version, directErr.getMessage());
			assertTrue("Prepared values must not be polluted on direct error", directConfig.getPreparedValueList().isEmpty());

			TestSQLConfig joinConfig = new TestSQLConfig(SQLConfig.DATABASE_SQLSERVER, version);
			UnsupportedOperationException joinErr = assertThrows(
					"Expected UnsupportedOperationException for JOIN regex version=" + version,
					UnsupportedOperationException.class,
					() -> joinConfig.regexJoin("~", false));
			assertUnsupportedMessage(version, joinErr.getMessage());
		}
	}

	@Test
	public void olderSqlServerStillAllowsLikeSearchOperator() throws Exception {
		TestSQLConfig config = buildWhereConfig(SQLConfig.DATABASE_SQLSERVER, "2022", "name$", "%abc%");
		String sql = config.gainSQL(true);
		assertTrue(sql, sql.contains("\"name\" LIKE ?"));
		assertEquals(Collections.singletonList("%abc%"), config.getPreparedValueList());
	}

	@Test
	public void nullAndEmptyRegExpValuesReturnEmptyWithoutErrorOnOlderSqlServer() {
		TestSQLConfig config = new TestSQLConfig(SQLConfig.DATABASE_SQLSERVER, "2022");
		assertEquals("", config.gainRegExpString("name~", "name", null, false, null));
		assertEquals("", config.gainRegExpString("name~", "name", Collections.emptyList(), false, null));
		assertTrue(config.getPreparedValueList().isEmpty());
	}

	@Test
	public void nonSqlServerDialectsRemainUnchanged() {
		assertEquals(
				"regexp_like(`name`, ?, 'c')",
				new TestSQLConfig(SQLConfig.DATABASE_MYSQL, "8.0.36").gainRegExpString("name~", "name", "^[0-9]+$", false));
		assertEquals(
				"`name` REGEXP BINARY ?",
				new TestSQLConfig(SQLConfig.DATABASE_MYSQL, "5.7.22").gainRegExpString("name~", "name", "^[0-9]+$", false));
		assertEquals(
				"`name` REGEXP ?",
				new TestSQLConfig(SQLConfig.DATABASE_MYSQL, "5.7.22").gainRegExpString("name*~", "name", "^[0-9]+$", true));
		assertEquals(
				"regexp_like(\"name\", ?, 'i')",
				new TestSQLConfig(SQLConfig.DATABASE_ORACLE, "19.0").gainRegExpString("name*~", "name", "^[0-9]+$", true));
		assertEquals(
				"\"name\" ~ ?",
				new TestSQLConfig(SQLConfig.DATABASE_POSTGRESQL, "16.0").gainRegExpString("name~", "name", "^[0-9]+$", false));
		assertEquals(
				"\"name\" ~* ?",
				new TestSQLConfig(SQLConfig.DATABASE_POSTGRESQL, "16.0").gainRegExpString("name*~", "name", "^[0-9]+$", true));
		assertEquals(
				"regexp_like(lower(\"name\"), lower(?))",
				new TestSQLConfig(SQLConfig.DATABASE_PRESTO, "0.280").gainRegExpString("name*~", "name", "^[0-9]+$", true));
		assertEquals(
				"regexp_like(lower(\"name\"), lower(?))",
				new TestSQLConfig(SQLConfig.DATABASE_TRINO, "450").gainRegExpString("name*~", "name", "^[0-9]+$", true));
		assertEquals(
				"match(lower(`name`), lower(?))",
				new TestSQLConfig(SQLConfig.DATABASE_CLICKHOUSE, "24.0").gainRegExpString("name*~", "name", "^[0-9]+$", true));
		assertEquals(
				"name RLIKE ?",
				new TestSQLConfig(SQLConfig.DATABASE_ELASTICSEARCH, "8.0").gainRegExpString("name~", "name", "^[0-9]+$", false));
		assertEquals(
				"lower(\"name\") REGEXP lower(?)",
				new TestSQLConfig(SQLConfig.DATABASE_HIVE, "3.1").gainRegExpString("name*~", "name", "^[0-9]+$", true));
		assertEquals(
				"\"name\" ~* ?",
				new TestSQLConfig(SQLConfig.DATABASE_KINGBASE_SQLSERVER, "9.0.0").gainRegExpString("name*~", "name", "^[0-9]+$", true));
	}

	private static void assertUnsupportedMessage(String version, String message) {
		assertTrue("Message should mention SQL Server (version=" + version + "): " + message,
				message != null && message.contains("SQL Server"));
		assertTrue("Message should mention REGEXP_LIKE (version=" + version + "): " + message,
				message.contains("REGEXP_LIKE"));
		assertTrue("Message should mention 2025 (version=" + version + "): " + message,
				message.contains("2025"));
		assertTrue("Message should suggest key$ (version=" + version + "): " + message,
				message.contains("key$"));
	}

	private static TestSQLConfig buildWhereConfig(String database, String version, String key, Object value)
			throws Exception {
		Map<String, Object> request = new LinkedHashMap<>();
		request.put(key, value);

		AbstractSQLConfig.Callback<Long, Map<String, Object>, List<Object>> callback =
				new AbstractSQLConfig.SimpleCallback<Long, Map<String, Object>, List<Object>>() {
					@Override
					public SQLConfig<Long, Map<String, Object>, List<Object>> getSQLConfig(
							RequestMethod method,
							String db,
							String datasource,
							String namespace,
							String catalog,
							String schema,
							String table) {
						return new TestSQLConfig(database, version, method, table);
					}
				};

		TestSQLConfig config = (TestSQLConfig) AbstractSQLConfig.newSQLConfig(
				RequestMethod.GET, "User", null, request, null, false, callback);
		config.setDatabase(SQLConfig.DATABASE_KINGBASE_SQLSERVER.equals(database)
				? SQLConfig.DATABASE_KINGBASE_AUTO
				: database);
		return config;
	}

	static class TestSQLConfig extends AbstractSQLConfig<Long, Map<String, Object>, List<Object>> {
		private final String sqlDatabase;
		private final String version;

		TestSQLConfig(String database, String version) {
			this(database, version, RequestMethod.GET, "User");
		}

		TestSQLConfig(String database, String version, RequestMethod method, String table) {
			super(method, table);
			this.sqlDatabase = database;
			this.version = version;
			setDatabase(SQLConfig.DATABASE_KINGBASE_SQLSERVER.equals(database)
					? SQLConfig.DATABASE_KINGBASE_AUTO
					: database);
			setSchema("sys");
			setPrepared(true);
			setPreparedValueList(new ArrayList<>());
		}

		@Override
		public String gainSQLDatabase() {
			return sqlDatabase;
		}

		@Override
		public String gainDBVersion() {
			return version;
		}

		@Override
		public String gainDBUri() {
			return "jdbc:test://localhost/test";
		}

		@Override
		public String gainDBAccount() {
			return "test";
		}

		@Override
		public String gainDBPassword() {
			return "test";
		}

		@Override
		protected void onJoinNotRelation(
				String sql,
				String quote,
				Join<Long, Map<String, Object>, List<Object>> join,
				String table,
				List<Join.On> onList,
				Join.On on) {
			// Allow negated JOIN ON relations in unit tests.
		}

		@Override
		protected void onJoinComplexRelation(
				String sql,
				String quote,
				Join<Long, Map<String, Object>, List<Object>> join,
				String table,
				List<Join.On> onList,
				Join.On on) {
			// Allow complex regex JOIN ON relations in unit tests.
		}

		String regexJoin(String relation, boolean negated) {
			Join<Long, Map<String, Object>, List<Object>> join = new Join<>();
			Join.On on = new Join.On();
			on.setOriginKey((negated ? "pattern!" : "pattern") + relation + "@");
			on.setKey("pattern");
			on.setTargetTable("User");
			on.setTargetKey("name");
			on.setRelateType(relation);
			if (negated) {
				on.setLogic(new Logic("!"));
			}
			return concatJoinOn("", getQuote(), join, "Comment", Collections.singletonList(on));
		}
	}
}
