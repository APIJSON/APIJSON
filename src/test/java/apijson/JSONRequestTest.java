package apijson;

import static org.junit.Assert.assertEquals;

import java.util.Locale;

import org.junit.Test;

public class JSONRequestTest {

	@Test
	public void recoverDividerUsesLocaleIndependentKeys() {
		Locale original = Locale.getDefault();
		Locale display = Locale.getDefault(Locale.Category.DISPLAY);
		Locale format = Locale.getDefault(Locale.Category.FORMAT);
		try {
			Locale.setDefault(Locale.forLanguageTag("tr-TR"));
			assertEquals("invoice_id", JSONRequest.recoverUnderline("invoiceId", false));
			assertEquals("INVOICE_ID", JSONRequest.recoverUnderline("invoiceId", true));
			assertEquals("invoice-Id", JSONRequest.recoverHyphen("invoiceId", null));
		} finally {
			Locale.setDefault(original);
			Locale.setDefault(Locale.Category.DISPLAY, display);
			Locale.setDefault(Locale.Category.FORMAT, format);
		}
	}
}
