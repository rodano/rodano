package ch.rodano.core.model.rules.formula;

import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class OperatorTest {
	@ParameterizedTest
	@EnumSource(Operator.class)
	@DisplayName("Each arithmetic operator can be looked up by its symbol")
	public void resolvesOperatorSymbols(final Operator operator) {
		assertEquals(Optional.of(operator), Operator.getOperatorFromChar(operator.symbol));
	}

	@Test
	@DisplayName("Arithmetic operators use the standard addition, subtraction, multiplication and division symbols")
	public void exposesArithmeticSymbols() {
		assertEquals('+', Operator.PLUS.symbol);
		assertEquals('-', Operator.MINUS.symbol);
		assertEquals('*', Operator.MULTIPLY.symbol);
		assertEquals('/', Operator.DIVIDE.symbol);
	}

	@Test
	@DisplayName("Unsupported arithmetic symbols do not resolve to an operator")
	public void rejectsUnknownSymbols() {
		assertTrue(Operator.getOperatorFromChar('%').isEmpty());
		assertTrue(Operator.getOperatorFromChar(' ').isEmpty());
		assertTrue(Operator.getOperatorFromChar('\0').isEmpty());
	}
}
