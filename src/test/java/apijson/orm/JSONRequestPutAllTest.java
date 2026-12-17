package apijson.orm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;

import org.junit.Before;
import org.junit.Test;

public class JSONRequestPutAllTest {

	@Before
	public void setUp() {
		KingbaseCompatibilityTest.installJsonParser();
	}

	@Test
	public void putsAllCopiesEveryEntry() {
		Map<String, Object> source = new LinkedHashMap<>();
		source.put("id", 38710);
		source.put("@column", "id,name");

		JSONRequest request = new JSONRequest().putsAll(source);

		assertEquals(new LinkedHashSet<>(Arrays.asList("id", "@column")), request.keySet());
		assertEquals(38710, request.get("id"));
		assertEquals("id,name", request.get("@column"));
	}

	@Test
	public void putAllKeepsExistingEntriesForNullOrEmptyMap() {
		JSONRequest request = new JSONRequest("id", 38710);

		request.putAll(null);
		request.putAll(Collections.<String, Object>emptyMap());

		assertEquals(1, request.size());
		assertTrue(request.containsKey("id"));
	}
}
