package apijson.orm;

import apijson.RequestMethod;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.lang.reflect.Proxy;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * issue #903：LEFT JOIN 副表用 "@role": "OWNER" 时，主表中其它用户的行不应该导致整个请求返回 401
 */
public class JoinOwnerRoleTest {
	private static final long VISITOR_ID = 82001L;
	private static final long OTHER_ID = 38710L;

	private Map<String, Map<RequestMethod, String[]>> previousAccessMap;

	@Before
	public void setUp() {
		KingbaseCompatibilityTest.installJsonParser();
		previousAccessMap = AbstractVerifier.ACCESS_MAP;
		AbstractVerifier.ACCESS_MAP = new HashMap<>(previousAccessMap);
		for (String table : Arrays.asList("Comment", "Moment", "User")) {
			AbstractVerifier.ACCESS_MAP.put(table, Collections.singletonMap(RequestMethod.GET
					, new String[] {AbstractVerifier.LOGIN, AbstractVerifier.OWNER}));
		}
	}

	@After
	public void tearDown() {
		AbstractVerifier.ACCESS_MAP = previousAccessMap;
	}

	@Test
	public void rowsOfOtherUsersHaveNoViceTableInsteadOfFailing() throws Exception {
		TestParser parser = new TestParser();
		parser.rows.put("Comment", new Object[][] {
				{4L, OTHER_ID, null, null},
				{114L, VISITOR_ID, 15L, VISITOR_ID}
		});

		List<Object> list = query(parser, joinRequest("Moment", "userId@", "id,userId"));

		assertEquals(2, list.size());
		assertEquals(OTHER_ID, table(list.get(0), "Comment").get("userId"));
		assertNull(table(list.get(0), "Moment"));
		assertEquals(15L, table(list.get(1), "Moment").get("id"));
		assertTrue(parser.sqlList.get(0), parser.sqlList.get(0).contains("(`userId` = '" + VISITOR_ID + "')")
				|| parser.sqlList.get(0).contains("(`userId` = " + VISITOR_ID + ")"));
	}

	@Test
	public void joinedDataOfOtherUsersIsStillRejected() throws Exception {
		TestParser parser = new TestParser();
		parser.rows.put("Comment", new Object[][] {{4L, OTHER_ID, 470L, OTHER_ID}});

		Map<String, Object> response = parser.parseResponse(joinRequest("Moment", "userId@", "id,userId"));

		assertEquals(401, response.get("code"));
		assertTrue(String.valueOf(response.get("msg")).contains("不允许 OWNER 用户的 GET 请求"));
	}

	@Test
	public void rowExcludedByOwnerIsNotCachedForOtherObjects() throws Exception {
		TestParser parser = new TestParser();
		parser.rows.put("Comment", new Object[][] {{4L, OTHER_ID, null, null}});
		parser.rows.put("User", new Object[][] {{OTHER_ID, "TommyLemon"}});

		Map<String, Object> user = new LinkedHashMap<>();
		user.put("id", OTHER_ID);
		user.put("@column", "id,name");
		Map<String, Object> request = joinRequest("User", "id@", "id,name");
		request.put("User", user);

		Map<String, Object> response = parser.parseResponse(request);

		assertEquals(String.valueOf(response.get("msg")), 200, response.get("code"));
		assertEquals("TommyLemon", table(response, "User").get("name"));
	}

	private static Map<String, Object> joinRequest(String table, String key, String column) {
		Map<String, Object> comment = new LinkedHashMap<>();
		comment.put("@column", "id,userId");

		Map<String, Object> vice = new LinkedHashMap<>();
		vice.put("@role", "OWNER");
		vice.put("@column", column);
		vice.put(key, "/Comment/userId");

		Map<String, Object> array = new LinkedHashMap<>();
		array.put("join", "</" + table + "/" + key);
		array.put("Comment", comment);
		array.put(table, vice);

		Map<String, Object> request = new LinkedHashMap<>();
		request.put("[]", array);
		return request;
	}

	@SuppressWarnings("unchecked")
	private static List<Object> query(TestParser parser, Map<String, Object> request) throws Exception {
		Map<String, Object> response = parser.parseResponse(request);
		assertEquals(String.valueOf(response.get("msg")), 200, response.get("code"));
		return (List<Object>) response.get("[]");
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> table(Object item, String name) {
		return (Map<String, Object>) ((Map<String, Object>) item).get(name);
	}

	private static ResultSet resultSet(List<String> columns, List<String> tables, Object[][] rows) {
		int[] row = {-1};
		ResultSetMetaData metaData = (ResultSetMetaData) Proxy.newProxyInstance(JoinOwnerRoleTest.class.getClassLoader()
				, new Class<?>[] {ResultSetMetaData.class}, (proxy, method, args) -> {
					switch (method.getName()) {
						case "getColumnCount":
							return columns.size();
						case "getColumnLabel":
						case "getColumnName":
							return columns.get((int) args[0] - 1);
						case "getTableName":
							return tables.get((int) args[0] - 1);
						default:
							return JoinColumnOwnershipTest.defaultValue(method.getReturnType());
					}
				});
		return (ResultSet) Proxy.newProxyInstance(JoinOwnerRoleTest.class.getClassLoader()
				, new Class<?>[] {ResultSet.class}, (proxy, method, args) -> {
					switch (method.getName()) {
						case "next":
							return ++ row[0] < rows.length;
						case "getMetaData":
							return metaData;
						case "getObject":
							return rows[row[0]][(int) args[0] - 1];
						default:
							return JoinColumnOwnershipTest.defaultValue(method.getReturnType());
					}
				});
	}

	private static class TestConfig extends AbstractSQLConfig<Long, Map<String, Object>, List<Object>> {
		private TestConfig(RequestMethod method, String table) {
			super(method, table);
			setDatabase(DATABASE_MYSQL);
		}

		@Override
		public String gainDBVersion() {
			return "8.0.11";
		}

		@Override
		public String gainDBUri() {
			return "jdbc:mysql://localhost:3306";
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

	private static class TestParser extends AbstractParser<Long, Map<String, Object>, List<Object>> {
		private final Map<String, Object[][]> rows = new HashMap<>();
		private final List<String> sqlList = new ArrayList<>();

		private TestParser() {
			super(RequestMethod.GET, false);
			setNeedVerifyRole(true);
			setVisitor(new Visitor<Long>() {
				@Override
				public Long getId() {
					return VISITOR_ID;
				}

				@Override
				public List<Long> getContactIdList() {
					return null;
				}
			});
		}

		@Override
		public ObjectParser<Long, Map<String, Object>, List<Object>> createObjectParser(
				Map<String, Object> request, String parentPath,
				SQLConfig<Long, Map<String, Object>, List<Object>> arrayConfig,
				boolean isSubquery, boolean isTable, boolean isArrayMainTable) throws Exception {
			return new AbstractObjectParser<Long, Map<String, Object>, List<Object>>(
					request, parentPath, arrayConfig, isSubquery, isTable, isArrayMainTable) {
				@Override
				public SQLConfig<Long, Map<String, Object>, List<Object>> newSQLConfig(RequestMethod method
						, String table, String alias, Map<String, Object> request
						, List<Join<Long, Map<String, Object>, List<Object>>> joinList, boolean isProcedure) throws Exception {
					return AbstractSQLConfig.newSQLConfig(method, table, alias, request, joinList, isProcedure
							, new AbstractSQLConfig.SimpleCallback<Long, Map<String, Object>, List<Object>>() {
								@Override
								public SQLConfig<Long, Map<String, Object>, List<Object>> getSQLConfig(RequestMethod method
										, String database, String datasource, String namespace, String catalog, String schema, String table) {
									return new TestConfig(method, table);
								}
							});
				}
			}.setMethod(getMethod()).setParser(this);
		}

		@Override
		public Verifier<Long, Map<String, Object>, List<Object>> createVerifier() {
			return new AbstractVerifier<Long, Map<String, Object>, List<Object>>() {
				@Override
				public Parser<Long, Map<String, Object>, List<Object>> createParser() {
					return new TestParser();
				}

				@Override
				public Parser<Long, Map<String, Object>, List<Object>> getParser() {
					return TestParser.this;
				}

				@Override
				public AbstractVerifier<Long, Map<String, Object>, List<Object>> setParser(
						AbstractParser<Long, Map<String, Object>, List<Object>> parser) {
					return this;
				}

				@Override
				public String getVisitorIdKey(SQLConfig<Long, Map<String, Object>, List<Object>> config) {
					return "User".equals(config.getTable()) ? "id" : "userId";
				}
			};
		}

		@Override
		public SQLExecutor<Long, Map<String, Object>, List<Object>> createSQLExecutor() {
			return new AbstractSQLExecutor<Long, Map<String, Object>, List<Object>>() {
				@Override
				public ResultSet executeQuery(SQLConfig<Long, Map<String, Object>, List<Object>> config, String sql) throws Exception {
					sqlList.add(config.gainSQL(false));
					List<String> columns = new ArrayList<>(config.getColumn());
					List<String> tables = new ArrayList<>(Collections.nCopies(columns.size(), config.getTable()));
					if (config.getJoinList() != null) {
						for (Join<Long, Map<String, Object>, List<Object>> join : config.getJoinList()) {
							for (String column : join.getJoinConfig().getColumn()) {
								columns.add(column);
								tables.add(join.getTable());
							}
						}
					}
					return resultSet(columns, tables, rows.get(config.getTable()));
				}

				@Override
				protected Object getValue(SQLConfig<Long, Map<String, Object>, List<Object>> config, ResultSet rs
						, ResultSetMetaData rsmd, int row, Map<String, Object> table, int columnIndex, String label
						, Map<String, Map<String, Object>> childMap, Map<String, String> keyMap) throws Exception {
					return rs.getObject(columnIndex);
				}
			};
		}

		@Override
		public Object onFunctionParse(String key, String function, String parentPath, String currentName,
				Map<String, Object> currentObject, boolean containRaw) {
			return null;
		}

		@Override
		public Parser<Long, Map<String, Object>, List<Object>> createParser() {
			return new TestParser();
		}

		@Override
		public FunctionParser<Long, Map<String, Object>, List<Object>> createFunctionParser() {
			return null;
		}

		@Override
		public SQLConfig<Long, Map<String, Object>, List<Object>> createSQLConfig() {
			return new TestConfig(RequestMethod.GET, null);
		}
	}
}
