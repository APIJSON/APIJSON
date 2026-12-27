package apijson;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class StringUtilTest {

	@Test
	public void joinWithoutSeparatorUsesComma() {
		assertEquals("a,b,c", StringUtil.join(new String[]{"a", "b", "c"}));
		assertEquals("a", StringUtil.join(new String[]{"a"}));
		assertEquals("", StringUtil.join(new String[]{}));
	}

	@Test
	public void joinWithSeparator() {
		assertEquals("a b", StringUtil.join(new String[]{"a", "b"}, " "));
		assertEquals("a,b", StringUtil.join(new String[]{"a", "b"}, null));
	}

	@Test
	public void getPriceKeepsValueWithTrailingDot() {
		assertEquals("12.00", StringUtil.getPrice("12."));
		assertEquals("12.00", StringUtil.getPrice("￥12."));
		assertEquals("1.20", StringUtil.getPrice("1.2."));
		assertEquals("12.00元", StringUtil.getPrice("12.", StringUtil.PRICE_FORMAT_SUFFIX));
	}

	@Test
	public void getPrice() {
		assertEquals("12.00", StringUtil.getPrice("12"));
		assertEquals("12.50", StringUtil.getPrice("12.5"));
		assertEquals("0.50", StringUtil.getPrice(".5"));
		assertEquals("12.35", StringUtil.getPrice("￥12.345"));
		assertEquals("0.00", StringUtil.getPrice(""));
		assertEquals("0.00", StringUtil.getPrice("."));
		assertEquals("￥12.00", StringUtil.getPrice("12", StringUtil.PRICE_FORMAT_PREFIX));
	}

	@Test
	public void splitTreatsSeparatorAsLiteral() {
		assertArrayEquals(new String[]{"a", "b"}, StringUtil.split("a.b", "."));
		assertArrayEquals(new String[]{"a", "b"}, StringUtil.split("a|b", "|"));
		assertArrayEquals(new String[]{"a", "b"}, StringUtil.split("a$b", "$"));
		assertArrayEquals(new String[]{"a", "b", "c"}, StringUtil.split("a,b,c", ","));
	}

	@Test
	public void formatDotAndDollarRemoveDivider() {
		assertEquals("aBCdEfg", JSONResponse.formatDot("A.b.cd.Efg"));
		assertEquals("aBCdEfg", JSONResponse.formatDollar("A$b$cd$Efg"));
	}
}
