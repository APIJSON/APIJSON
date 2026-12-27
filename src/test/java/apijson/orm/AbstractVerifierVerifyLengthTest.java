package apijson.orm;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AbstractVerifierVerifyLengthTest {

	@Test
	public void notEqualRuleRejectsOnlyThatLength() throws Exception {
		assertTrue(AbstractVerifier.verifyLength("!=5", 3));
		assertTrue(AbstractVerifier.verifyLength("!=5", 6));
		assertFalse(AbstractVerifier.verifyLength("!=5", 5));
	}

	@Test
	public void comparisonRules() throws Exception {
		assertTrue(AbstractVerifier.verifyLength(">=2", 2));
		assertFalse(AbstractVerifier.verifyLength(">2", 2));
		assertTrue(AbstractVerifier.verifyLength("<=2", 2));
		assertFalse(AbstractVerifier.verifyLength("<2", 2));
		assertTrue(AbstractVerifier.verifyLength("=2", 2));
	}
}
