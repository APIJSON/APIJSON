package apijson;

import static org.junit.Assert.assertEquals;

import java.util.Calendar;
import java.util.GregorianCalendar;

import org.junit.Test;

public class LogTest {

	@Test
	public void defaultDateFormatUses24HourClock() {
		assertEquals("2026-12-31 15:04:05.000", Log.DATE_FORMAT.format(new GregorianCalendar(2026, Calendar.DECEMBER, 31, 15, 4, 5).getTime()));
		assertEquals("2026-12-31 03:04:05.000", Log.DATE_FORMAT.format(new GregorianCalendar(2026, Calendar.DECEMBER, 31, 3, 4, 5).getTime()));
		assertEquals("2026-12-31 00:30:00.000", Log.DATE_FORMAT.format(new GregorianCalendar(2026, Calendar.DECEMBER, 31, 0, 30, 0).getTime()));
		assertEquals("2026-12-31 12:30:00.000", Log.DATE_FORMAT.format(new GregorianCalendar(2026, Calendar.DECEMBER, 31, 12, 30, 0).getTime()));
	}
}
