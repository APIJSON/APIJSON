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
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class AbstractSQLConfigLikeSearchTest {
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
	public void singleWildcardWithLogicPrefixUsesSymmetricWildcards() throws Exception {
		TestSQLConfig notPercent = buildWhereConfig(SQLConfig.DATABASE_MYSQL, "name!%$", "alice");
		assertTrue(notPercent.gainSQL(true).contains("NOT (`name` LIKE ?)"));
		assertEquals(Collections.singletonList("%alice%"), notPercent.getPreparedValueList());
		assertTrue(notPercent.gainSQL(false).contains("NOT (`name` LIKE '%alice%')"));

		TestSQLConfig notPercentMulti = buildWhereConfig(SQLConfig.DATABASE_MYSQL, "name!%$", Arrays.asList("alice", "bob"));
		assertTrue(notPercentMulti.gainSQL(true).contains("NOT (`name` LIKE ? OR `name` LIKE ?)"));
		assertEquals(Arrays.asList("%alice%", "%bob%"), notPercentMulti.getPreparedValueList());

		TestSQLConfig andPercent = buildWhereConfig(SQLConfig.DATABASE_MYSQL, "name&%$", Arrays.asList("alice", "bob"));
		assertTrue(andPercent.gainSQL(true).contains("`name` LIKE ? AND `name` LIKE ?"));
		assertEquals(Arrays.asList("%alice%", "%bob%"), andPercent.getPreparedValueList());

		TestSQLConfig orPercent = buildWhereConfig(SQLConfig.DATABASE_MYSQL, "name|%$", Arrays.asList("alice", "bob"));
		assertTrue(orPercent.gainSQL(true).contains("`name` LIKE ? OR `name` LIKE ?"));
		assertEquals(Arrays.asList("%alice%", "%bob%"), orPercent.getPreparedValueList());

		TestSQLConfig notUnderscore = buildWhereConfig(SQLConfig.DATABASE_MYSQL, "name!_$", "a");
		assertTrue(notUnderscore.gainSQL(true).contains("NOT (`name` LIKE ?)"));
		assertEquals(Collections.singletonList("_a_"), notUnderscore.getPreparedValueList());

		TestSQLConfig andUnderscore = buildWhereConfig(SQLConfig.DATABASE_MYSQL, "name&_$", Arrays.asList("a", "b"));
		assertTrue(andUnderscore.gainSQL(true).contains("`name` LIKE ? AND `name` LIKE ?"));
		assertEquals(Arrays.asList("_a_", "_b_"), andUnderscore.getPreparedValueList());

		TestSQLConfig orUnderscore = buildWhereConfig(SQLConfig.DATABASE_MYSQL, "name|_$", Arrays.asList("a", "b"));
		assertTrue(orUnderscore.gainSQL(true).contains("`name` LIKE ? OR `name` LIKE ?"));
		assertEquals(Arrays.asList("_a_", "_b_"), orUnderscore.getPreparedValueList());
	}

	@Test
	public void singleWildcardWithDigitEndedColumnUsesSymmetricWildcards() throws Exception {
		TestSQLConfig percent = buildWhereConfig(SQLConfig.DATABASE_MYSQL, "address1%$", "main");
		assertTrue(percent.gainSQL(true).contains("`address1` LIKE ?"));
		assertEquals(Collections.singletonList("%main%"), percent.getPreparedValueList());

		TestSQLConfig underscore = buildWhereConfig(SQLConfig.DATABASE_MYSQL, "phone2_$", "5");
		assertTrue(underscore.gainSQL(true).contains("`phone2` LIKE ?"));
		assertEquals(Collections.singletonList("_5_"), underscore.getPreparedValueList());

		TestSQLConfig negatedDigit = buildWhereConfig(SQLConfig.DATABASE_POSTGRESQL, "address1!%$", "main");
		assertTrue(negatedDigit.gainSQL(true).contains("NOT (\"address1\" LIKE ?)"));
		assertEquals(Collections.singletonList("%main%"), negatedDigit.getPreparedValueList());
	}

	@Test
	public void singleWildcardWithLengthPrefixUsesSymmetricWildcards() throws Exception {
		TestSQLConfig lengthLike = buildWhereConfig(SQLConfig.DATABASE_MYSQL, "name[%$", "1");
		assertTrue(lengthLike.gainSQL(true).contains("length(`name`) LIKE ?"));
		assertEquals(Collections.singletonList("%1%"), lengthLike.getPreparedValueList());

		TestSQLConfig jsonLengthLike = buildWhereConfig(SQLConfig.DATABASE_MYSQL, "name{%$", "1");
		assertTrue(jsonLengthLike.gainSQL(true).contains("json_length(`name`) LIKE ?"));
		assertEquals(Collections.singletonList("%1%"), jsonLengthLike.getPreparedValueList());

		TestSQLConfig negatedLengthLike = buildWhereConfig(SQLConfig.DATABASE_MYSQL, "name[!%$", "1");
		assertTrue(negatedLengthLike.gainSQL(true).contains("NOT (length(`name`) LIKE ?)"));
		assertEquals(Collections.singletonList("%1%"), negatedLengthLike.getPreparedValueList());
	}

	@Test
	public void singleWildcardWithPrefixedKeyEscapesSpecialCharacters() throws Exception {
		TestSQLConfig escapedPercent = buildWhereConfig(SQLConfig.DATABASE_MYSQL, "name!%$", "a%b_c\\d");
		escapedPercent.gainSQL(true);
		assertEquals(Collections.singletonList("%a\\%b\\_c\\\\d%"), escapedPercent.getPreparedValueList());

		TestSQLConfig escapedUnderscore = buildWhereConfig(SQLConfig.DATABASE_MYSQL, "address1_$", "x_y");
		escapedUnderscore.gainSQL(true);
		assertEquals(Collections.singletonList("_x\\_y_"), escapedUnderscore.getPreparedValueList());
	}

	@Test
	public void standardAsymmetricAndRawLikePatternsRemainUnchanged() throws Exception {
		assertBoundPattern("name%$", "alice", "%alice%");
		assertBoundPattern("name_$", "a", "_a_");
		assertBoundPattern("name?%$", "alice", "alice%");
		assertBoundPattern("name!?%$", "alice", "alice%");
		assertBoundPattern("name%?$", "alice", "%alice");
		assertBoundPattern("name!%?$", "alice", "%alice");
		assertBoundPattern("name_%$", "a", "_a%");
		assertBoundPattern("name%_$", "a", "%a_");
		assertBoundPattern("name_?$", "a", "_a");
		assertBoundPattern("name?_$", "a", "a_");
		assertBoundPattern("name$", "%raw_val%", "%raw_val%");
		assertBoundPattern("name!$", "%raw_val%", "%raw_val%");
	}

	@Test
	public void duplicateWildcardsNullValuesAndDirectEdgeCallsHandledSafely() {
		assertThrows(IllegalArgumentException.class,
				() -> new TestSQLConfig(SQLConfig.DATABASE_MYSQL).gainLikeString("name%%$", "name", "a"));
		assertThrows(IllegalArgumentException.class,
				() -> new TestSQLConfig(SQLConfig.DATABASE_MYSQL).gainLikeString("name__$", "name", "a"));
		assertThrows(IllegalArgumentException.class,
				() -> new TestSQLConfig(SQLConfig.DATABASE_MYSQL).gainLikeString("name??$", "name", "a"));
		assertThrows(IllegalArgumentException.class,
				() -> new TestSQLConfig(SQLConfig.DATABASE_MYSQL).gainLikeString("name!%$", "name", null));

		TestSQLConfig shortPercent = new TestSQLConfig(SQLConfig.DATABASE_MYSQL);
		assertEquals("`name` LIKE ?", shortPercent.gainLikeString("%$", "name", "a"));
		assertEquals(Collections.singletonList("%a%"), shortPercent.getPreparedValueList());

		TestSQLConfig bareDollar = new TestSQLConfig(SQLConfig.DATABASE_MYSQL);
		assertEquals("`name` LIKE ?", bareDollar.gainLikeString("$", "name", "a"));
		assertEquals(Collections.singletonList("a"), bareDollar.getPreparedValueList());

		TestSQLConfig emptyKey = new TestSQLConfig(SQLConfig.DATABASE_MYSQL);
		assertEquals("`name` LIKE ?", emptyKey.gainLikeString("", "name", "a"));
		assertEquals(Collections.singletonList("a"), emptyKey.getPreparedValueList());

		TestSQLConfig loneQuestionPrefixed = new TestSQLConfig(SQLConfig.DATABASE_MYSQL);
		assertEquals("`address1` LIKE ?", loneQuestionPrefixed.gainLikeString("address1?$", "address1", "a"));
		assertEquals(Collections.singletonList("a"), loneQuestionPrefixed.getPreparedValueList());

		TestSQLConfig containFallback = new TestSQLConfig(SQLConfig.DATABASE_MYSQL);
		assertEquals("`tag` LIKE ?", containFallback.gainLikeString("tag<>", "tag", "[]"));
		assertEquals(Collections.singletonList("[]"), containFallback.getPreparedValueList());
	}

	private static void assertBoundPattern(String key, String value, String expectedPattern) throws Exception {
		TestSQLConfig config = buildWhereConfig(SQLConfig.DATABASE_MYSQL, key, value);
		config.gainSQL(true);
		assertEquals("key=" + key, Collections.singletonList(expectedPattern), config.getPreparedValueList());
	}

	private static TestSQLConfig buildWhereConfig(String database, String key, Object value) throws Exception {
		Map<String, Object> request = new LinkedHashMap<>();
		request.put(key, value);

		AbstractSQLConfig.Callback<Long, Map<String, Object>, List<Object>> callback =
				new AbstractSQLConfig.SimpleCallback<Long, Map<String, Object>, List<Object>>() {
					@Override
					public SQLConfig<Long, Map<String, Object>, List<Object>> getSQLConfig(
							RequestMethod method, String db, String datasource, String namespace,
							String catalog, String schema, String table) {
						return new TestSQLConfig(database, method, table);
					}
				};

		return (TestSQLConfig) AbstractSQLConfig.newSQLConfig(
				RequestMethod.GET, "User", null, request, null, false, callback);
	}

	private static class TestSQLConfig extends AbstractSQLConfig<Long, Map<String, Object>, List<Object>> {
		private final String sqlDatabase;

		TestSQLConfig(String database) {
			this(database, RequestMethod.GET, "User");
		}

		TestSQLConfig(String database, RequestMethod method, String table) {
			super(method, table);
			this.sqlDatabase = database;
			setDatabase(database);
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
			return "8.0.0";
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
	}
}
