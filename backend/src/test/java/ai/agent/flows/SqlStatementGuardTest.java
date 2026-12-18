package ai.agent.flows;

import ai.agent.errors.ValidationException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SqlStatementGuardTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT 1",
            "select * from pedidos",
            "SELECT 1;",
            "SELECT 1;  \n -- done\n",
            "SELECT 'a;b'",
            "SELECT 'it''s; fine'",
            "SELECT E'a\\';b'",
            "SELECT \"weird;name\" FROM t",
            "SELECT $$;$$",
            "SELECT $tag$ ; $$ ; $tag$",
            "/* ; */ SELECT 1",
            "/* outer /* inner ; */ still ; */ SELECT 1",
            "-- comment ; here\nSELECT 1",
            "  WITH x AS (SELECT 1) SELECT * FROM x",
            "TABLE pedidos",
            "VALUES (1), (2)",
            "EXPLAIN SELECT 1",
            "explain analyze select 1",
            "SHOW search_path",
            "(SELECT 1) UNION (SELECT 2)",
            "SELECT data ? 'a' FROM t",
            "SELECT $1"
    })
    void acceptsOneReadStatement(String sql) {
        assertThatCode(() -> SqlStatementGuard.check(sql)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT 1; SELECT 2",
            "SELECT 1; COMMIT; DELETE FROM pedidos",
            "SELECT 1;DELETE FROM pedidos",
            "SELECT 'a'; 'b'",
            "SELECT $$x$$; DROP TABLE t",
            "SELECT 1; /* c */ SELECT 2"
    })
    void refusesMoreThanOneStatement(String sql) {
        assertThatThrownBy(() -> SqlStatementGuard.check(sql)).isInstanceOf(ValidationException.class)
                .hasMessageContaining("Only one statement");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "DELETE FROM pedidos",
            "delete from pedidos",
            "-- x\nDELETE FROM pedidos",
            "/* SELECT */ UPDATE pedidos SET a = 1",
            "INSERT INTO t VALUES (1)",
            "COMMIT",
            "SET ROLE postgres",
            "DROP TABLE pedidos",
            "CALL p()",
            "\"SELECT\"",
            "   ",
            ""
    })
    void refusesWhatIsNotARead(String sql) {
        assertThatThrownBy(() -> SqlStatementGuard.check(sql)).isInstanceOf(ValidationException.class);
    }
}
