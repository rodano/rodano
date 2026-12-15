package ch.rodano.configuration.model.rules;

import java.time.ZonedDateTime;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import ch.rodano.configuration.model.field.PartialDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class OperatorTest {
	@Test
	@DisplayName("Equality dispatches string, numeric, boolean and date operands to their typed comparisons")
	public void comparesTypedEquality() {
		assertTrue(Operator.EQUALS.test(OperandType.STRING, "value", "value"));
		assertFalse(Operator.EQUALS.test(OperandType.STRING, "value", "VALUE"));
		assertTrue(Operator.NOT_EQUALS.test(OperandType.STRING, "one", "two"));
		assertFalse(Operator.NOT_EQUALS.test(OperandType.STRING, "one", "one"));
		assertTrue(Operator.EQUALS.test(OperandType.NUMBER, 2, 2.0));
		assertFalse(Operator.EQUALS.test(OperandType.NUMBER, 2, 2.5));
		assertTrue(Operator.NOT_EQUALS.test(OperandType.NUMBER, 2, 2.5));
		assertFalse(Operator.NOT_EQUALS.test(OperandType.NUMBER, 2, 2.0));
		assertTrue(Operator.EQUALS.test(OperandType.BOOLEAN, true, true));
		assertFalse(Operator.EQUALS.test(OperandType.BOOLEAN, true, false));
		assertTrue(Operator.NOT_EQUALS.test(OperandType.BOOLEAN, true, false));
		final var date = ZonedDateTime.parse("2020-06-15T12:00:00Z");
		assertTrue(Operator.EQUALS.test(OperandType.DATE, date, PartialDate.of(date)));
		assertFalse(Operator.EQUALS.test(OperandType.DATE, date, date.plusDays(1)));
		assertTrue(Operator.NOT_EQUALS.test(OperandType.DATE, date, date.plusDays(1)));
	}

	@Test
	@DisplayName("Numeric ordering distinguishes strict comparisons from inclusive equality boundaries")
	public void comparesNumericBoundaries() {
		assertTrue(Operator.GREATER.test(OperandType.NUMBER, 2.5, 2));
		assertFalse(Operator.GREATER.test(OperandType.NUMBER, 2, 2.0));
		assertFalse(Operator.GREATER.test(OperandType.NUMBER, -2, 2));
		assertTrue(Operator.GREATER_EQUALS.test(OperandType.NUMBER, 2, 2.0));
		assertTrue(Operator.GREATER_EQUALS.test(OperandType.NUMBER, 2.5, 2));
		assertFalse(Operator.GREATER_EQUALS.test(OperandType.NUMBER, -2, 2));
		assertTrue(Operator.LOWER.test(OperandType.NUMBER, -2, 2));
		assertFalse(Operator.LOWER.test(OperandType.NUMBER, 2, 2.0));
		assertFalse(Operator.LOWER.test(OperandType.NUMBER, 3, 2));
		assertTrue(Operator.LOWER_EQUALS.test(OperandType.NUMBER, 2, 2.0));
		assertTrue(Operator.LOWER_EQUALS.test(OperandType.NUMBER, -2, 2));
		assertFalse(Operator.LOWER_EQUALS.test(OperandType.NUMBER, 3, 2));
	}

	@Test
	@DisplayName("Date ordering distinguishes strict comparisons from inclusive equality boundaries")
	public void comparesDateBoundaries() {
		final var earlier = ZonedDateTime.parse("2020-06-15T12:00:00Z");
		final var later = earlier.plusDays(1);
		assertTrue(Operator.GREATER.test(OperandType.DATE, later, earlier));
		assertFalse(Operator.GREATER.test(OperandType.DATE, earlier, earlier));
		assertFalse(Operator.GREATER.test(OperandType.DATE, earlier, later));
		assertTrue(Operator.GREATER_EQUALS.test(OperandType.DATE, earlier, earlier));
		assertTrue(Operator.GREATER_EQUALS.test(OperandType.DATE, later, earlier));
		assertFalse(Operator.GREATER_EQUALS.test(OperandType.DATE, earlier, later));
		assertTrue(Operator.LOWER.test(OperandType.DATE, earlier, later));
		assertFalse(Operator.LOWER.test(OperandType.DATE, earlier, earlier));
		assertFalse(Operator.LOWER.test(OperandType.DATE, later, earlier));
		assertTrue(Operator.LOWER_EQUALS.test(OperandType.DATE, earlier, earlier));
		assertTrue(Operator.LOWER_EQUALS.test(OperandType.DATE, earlier, later));
		assertFalse(Operator.LOWER_EQUALS.test(OperandType.DATE, later, earlier));
	}

	@ParameterizedTest
	@EnumSource(value = Operator.class, names = { "GREATER", "GREATER_EQUALS", "LOWER", "LOWER_EQUALS" })
	@DisplayName("Ordering comparisons do not match when either numeric or date operand is missing")
	public void rejectsMissingOrderingOperands(final Operator operator) {
		assertFalse(operator.test(OperandType.NUMBER, null, 2));
		assertFalse(operator.test(OperandType.NUMBER, 2, null));
		assertFalse(operator.test(OperandType.NUMBER, null, null));
		final var date = ZonedDateTime.parse("2020-06-15T12:00:00Z");
		assertFalse(operator.test(OperandType.DATE, null, date));
		assertFalse(operator.test(OperandType.DATE, date, null));
		assertFalse(operator.test(OperandType.DATE, null, null));
	}

	@Test
	@DisplayName("Text containment checks substrings with case-sensitive matching")
	public void comparesTextContainment() {
		assertTrue(Operator.CONTAINS.test(OperandType.STRING, "alpha beta", "beta"));
		assertFalse(Operator.CONTAINS.test(OperandType.STRING, "alpha beta", "Beta"));
		assertTrue(Operator.CONTAINS.test(OperandType.STRING, "alpha", ""));
		assertTrue(Operator.NOT_CONTAINS.test(OperandType.STRING, "alpha beta", "gamma"));
		assertFalse(Operator.NOT_CONTAINS.test(OperandType.STRING, "alpha beta", "alpha"));
	}

	@ParameterizedTest
	@EnumSource(value = OperandType.class, names = { "STRING", "NUMBER", "DATE", "BOOLEAN" })
	@DisplayName("Unary null predicates dispatch across all supported operand types")
	public void checksMissingValues(final OperandType type) {
		assertTrue(Operator.NULL.test(type, null));
		assertFalse(Operator.NOT_NULL.test(type, null));
	}

	@Test
	@DisplayName("Null predicates distinguish populated text, numeric, boolean and date operands")
	public void checksPopulatedValues() {
		assertFalse(Operator.NULL.test(OperandType.STRING, ""));
		assertTrue(Operator.NOT_NULL.test(OperandType.STRING, ""));
		assertFalse(Operator.NULL.test(OperandType.NUMBER, 0));
		assertTrue(Operator.NOT_NULL.test(OperandType.NUMBER, 0));
		assertFalse(Operator.NULL.test(OperandType.BOOLEAN, false));
		assertTrue(Operator.NOT_NULL.test(OperandType.BOOLEAN, false));
		final var date = ZonedDateTime.parse("2020-06-15T12:00:00Z");
		assertFalse(Operator.NULL.test(OperandType.DATE, date));
		assertTrue(Operator.NOT_NULL.test(OperandType.DATE, date));
	}

	@Test
	@DisplayName("Blank predicates distinguish whitespace and missing text from populated values")
	public void checksBlankValues() {
		assertTrue(Operator.BLANK.test(OperandType.STRING, null));
		assertTrue(Operator.BLANK.test(OperandType.STRING, ""));
		assertTrue(Operator.BLANK.test(OperandType.STRING, " \t\n"));
		assertFalse(Operator.BLANK.test(OperandType.STRING, "value"));
		assertFalse(Operator.NOT_BLANK.test(OperandType.STRING, null));
		assertFalse(Operator.NOT_BLANK.test(OperandType.STRING, " \t"));
		assertTrue(Operator.NOT_BLANK.test(OperandType.STRING, "value"));
	}

	@Test
	@DisplayName("Unsupported operand types and argument counts are rejected")
	public void rejectsUnsupportedComparisons() {
		assertThrows(UnsupportedOperationException.class, () -> Operator.GREATER.test(OperandType.STRING, "a", "b"));
		assertThrows(UnsupportedOperationException.class, () -> Operator.LOWER.test(OperandType.BOOLEAN, true, false));
		assertThrows(UnsupportedOperationException.class, () -> Operator.CONTAINS.test(OperandType.NUMBER, 12, 2));
		assertThrows(UnsupportedOperationException.class, () -> Operator.BLANK.test(OperandType.NUMBER, 0));
		assertThrows(UnsupportedOperationException.class, () -> Operator.EQUALS.test(OperandType.STRING, "value"));
		assertThrows(UnsupportedOperationException.class, () -> Operator.NULL.test(OperandType.STRING, "a", "b"));
	}

	@Test
	@DisplayName("Operator metadata identifies value requirements, negation and localized labels")
	public void exposesOperatorMetadata() {
		assertTrue(Operator.EQUALS.hasValue());
		assertFalse(Operator.EQUALS.isNegate());
		assertTrue(Operator.NOT_EQUALS.isNegate());
		assertTrue(Operator.NOT_CONTAINS.isNegate());
		assertFalse(Operator.NULL.hasValue());
		assertFalse(Operator.BLANK.hasValue());
		assertEquals(Operator.EQUALS.getLabels().get("en"), Operator.EQUALS.getLocalizedLabel("en"));
	}
}
