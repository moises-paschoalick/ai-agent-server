package ai.agent.flows;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.Map;
import java.util.Set;

import static ai.agent.flows.TestFlows.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MsgPathAndExpressionsTest {

    private final Expressions expressions = new Expressions(Set.of("STORE_URL"), Map.of("STORE_URL", "https://shop.test", "DATABASE_URL", "secret")::get);
    private final JsonNode msg = json("""
            {"payload": {"quantity": 3, "items": [{"name": "pen"}, {"name": "ink"}], "ok": true},
             "headers": {"content-type": "application/json", "x.y": "dotted"}}""");

    @Test
    void pathsWithFieldsIndexesDashesAndQuotes() {
        assertThat(MsgPath.parse("msg.payload.items[1].name").get(msg)).isEqualTo(json("\"ink\""));
        assertThat(MsgPath.parse("msg.headers.content-type").get(msg)).isEqualTo(json("\"application/json\""));
        assertThat(MsgPath.parse("msg.headers[\"x.y\"]").get(msg)).isEqualTo(json("\"dotted\""));
        assertThat(MsgPath.parse("msg.payload.items[5].name").get(msg)).isNull();
        assertThat(MsgPath.parse("msg.payload.quantity.deeper").get(msg)).isNull();
        assertThatThrownBy(() -> MsgPath.parse("msg..a")).hasMessageContaining("empty field");
        assertThatThrownBy(() -> MsgPath.parse("msg.a[x]")).hasMessageContaining("invalid index");
        assertThatThrownBy(() -> MsgPath.parseMsg("payload.a", false)).hasMessageContaining("must start with 'msg'");
    }

    @Test
    void setCreatesTheWayAndRemoveDeletes() {
        ObjectNode m = (ObjectNode) json("{}");
        MsgPath.parse("msg.a.b[0].c").set(m, json("1"));
        assertThat(m).isEqualTo(json("{\"a\":{\"b\":[{\"c\":1}]}}"));
        MsgPath.parse("msg.a.b").remove(m);
        assertThat(m).isEqualTo(json("{\"a\":{}}"));
    }

    @Test
    void wholeExpressionKeepsTheType() {
        assertThat(expressions.resolve("{{msg.payload.quantity}}", msg)).isEqualTo(json("3"));
        assertThat(expressions.resolve(" {{ msg.payload.ok }} ", msg)).isEqualTo(json("true"));
        assertThat(expressions.resolve("{{msg.payload.items}}", msg)).isEqualTo(json("[{\"name\":\"pen\"},{\"name\":\"ink\"}]"));
    }

    @Test
    void mixedWithTextBecomesText() {
        assertThat(expressions.resolve("qty {{msg.payload.quantity}} of {{msg.payload.items[0].name}}", msg)).isEqualTo(json("\"qty 3 of pen\""));
        assertThat(expressions.text("{{env.STORE_URL}}/orders", msg)).isEqualTo("https://shop.test/orders");
    }

    @Test
    void missingPathIsEmpty() {
        assertThat(expressions.resolve("{{msg.nothing.here}}", msg).isNull()).isTrue();
        assertThat(expressions.resolve("[{{msg.nothing}}]", msg)).isEqualTo(json("\"[]\""));
    }

    @Test
    void templatesAreWalked() {
        JsonNode body = expressions.resolve(json("{\"q\":\"{{msg.payload.quantity}}\",\"list\":[\"{{msg.payload.ok}}\",2]}"), msg);
        assertThat(body).isEqualTo(json("{\"q\":3,\"list\":[true,2]}"));
    }

    @Test
    void onlyAllowedVariablesAndValidSyntax() {
        assertThat(expressions.problems("{{env.DATABASE_URL}}")).singleElement().asString().contains("DATABASE_URL").contains("AGENT_FLOWS_ENV");
        assertThat(expressions.problems("{{env.STORE_URL}}")).isEmpty();
        assertThat(expressions.problems("{{secrets.x}}")).singleElement().asString().contains("msg or env");
        assertThat(expressions.problems("{{msg.a")).singleElement().asString().contains("unclosed");
        assertThat(expressions.problems(json("{\"h\":{\"x\":\"{{env.HOME}}\"}}"))).hasSize(1);
        assertThatThrownBy(() -> expressions.resolve("{{env.DATABASE_URL}}", msg)).hasMessageContaining("AGENT_FLOWS_ENV");
    }
}
