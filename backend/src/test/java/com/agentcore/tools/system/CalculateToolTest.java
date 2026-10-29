package com.agentcore.tools.system;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CalculateToolTest {

    private final CalculateTool tool = new CalculateTool();

    private String calc(String expression) {
        return tool.execute("{\"expression\":\"" + expression + "\"}");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "round((1250*0.15)+32, 2) | 219.5",
            "2+3*2^3^2               | 1538",
            "(2+3)*4                 | 20",
            "-2^2                    | -4",
            "--3                     | 3",
            "0.1+0.2                 | 0.3",
            "10/4                    | 2.5",
            "1/3                     | 0.3333333333333333",
            "2^-1                    | 0.5",
            "2^0.5                   | 1.414213562373095",
            "sqrt(16) + abs(-3)      | 7",
            "floor(2.7) + ceil(2.1)  | 5",
            "round(2.5)              | 3",
            "min(4, 2, 8) * max(1,3) | 6",
            "1e3                     | ERROR",
            "  7  *  6               | 42",
            "100 - 100               | 0",
    })
    void evaluates(String expression, String expected) {
        if (expected.equals("ERROR")) {
            assertThat(attempt(expression)).startsWith("Error:");
        } else {
            assertThat(calc(expression)).isEqualTo(expected);
        }
    }

    private String attempt(String expression) {
        try {
            return calc(expression);
        } catch (RuntimeException e) {
            return "Error: " + e.getMessage();
        }
    }

    @Test
    void errorsSayWhatIsWrong() {
        assertThatThrownBy(() -> calc("1/0")).isInstanceOf(ArithmeticException.class).hasMessageContaining("division by zero");
        assertThatThrownBy(() -> calc("sqrt(-1)")).hasMessageContaining("negative");
        assertThatThrownBy(() -> calc("2+")).hasMessageContaining("ended too early");
        assertThatThrownBy(() -> calc("(1+2")).hasMessageContaining("expected ')'");
        assertThatThrownBy(() -> calc("java.lang.System.exit(0)")).hasMessageContaining("unknown function 'java'");
        assertThatThrownBy(() -> calc("round(1, 2, 3)")).hasMessageContaining("round takes 1 or 2");
        assertThatThrownBy(() -> calc("1".repeat(501))).hasMessageContaining("500");
        assertThatThrownBy(() -> calc("(".repeat(60) + "1" + ")".repeat(60))).hasMessageContaining("nested too deeply");
        assertThatThrownBy(() -> tool.execute("{}")).hasMessageContaining("expression is required");
    }
}
