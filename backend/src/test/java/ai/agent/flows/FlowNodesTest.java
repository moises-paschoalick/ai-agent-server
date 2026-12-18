package ai.agent.flows;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import static ai.agent.flows.TestFlows.*;
import static org.assertj.core.api.Assertions.assertThat;

class FlowNodesTest {

    private final SetNode set = new SetNode();
    private final SwitchNode sw = new SwitchNode();
    private final ToolOutputNode output = new ToolOutputNode();

    private NodeResult runSwitch(String config, String msg) {
        JsonNode c = json(config);
        assertThat(sw.validate(c)).isEmpty();
        return sw.run(msg(msg), c, context("sw"));
    }

    private static int port(NodeResult r) {
        assertThat(r.outputs()).hasSize(1);
        return r.outputs().getFirst().port();
    }

    @Test
    void setAssignsKeepsTypesAndRemoves() {
        JsonNode config = json("""
                {"operations": [
                  {"op": "set", "path": "msg.payload.status", "value": "ok"},
                  {"op": "set", "path": "msg.payload.copy", "value": "{{msg.payload.quantity}}"},
                  {"op": "delete", "path": "msg.headers"}]}""");
        assertThat(set.validate(config)).isEmpty();
        NodeResult r = set.run(msg("{\"payload\":{\"quantity\":3},\"headers\":{\"a\":1}}"), config, context("s"));
        assertThat(port(r)).isZero();
        assertThat(r.outputs().getFirst().msg()).isEqualTo(json("{\"payload\":{\"quantity\":3,\"status\":\"ok\",\"copy\":3}}"));
    }

    @Test
    void setValidation() {
        assertThat(set.validate(json("{}"))).containsExactly("operations must be a list");
        assertThat(set.validate(json("{\"operations\":[{\"op\":\"set\",\"path\":\"msg\"}]}")))
                .anyMatch(p -> p.contains("must name a field")).anyMatch(p -> p.contains("needs a value"));
    }

    @Test
    void betweenWithElse() {
        String config = "{\"property\":\"msg.statusCode\",\"rules\":[{\"op\":\"between\",\"value\":200,\"value2\":299},{\"op\":\"else\"}]}";
        assertThat(port(runSwitch(config, "{\"statusCode\":200}"))).isZero();
        assertThat(port(runSwitch(config, "{\"statusCode\":500}"))).isEqualTo(1);
        assertThat(port(runSwitch(config, "{\"statusCode\":299}"))).isZero();
    }

    @Test
    void noMatchEndsThePath() {
        NodeResult r = runSwitch("{\"property\":\"msg.statusCode\",\"rules\":[{\"op\":\"eq\",\"value\":200}]}", "{\"statusCode\":404}");
        assertThat(r.outputs()).isEmpty();
        assertThat(r.finished()).isFalse();
    }

    @Test
    void allModeSendsToEveryMatchAndElseOnlyWithoutOne() {
        String config = "{\"property\":\"msg.n\",\"mode\":\"all\",\"rules\":[{\"op\":\"gt\",\"value\":1},{\"op\":\"lt\",\"value\":10},{\"op\":\"else\"}]}";
        assertThat(runSwitch(config, "{\"n\":5}").outputs()).extracting(NodeResult.Output::port).containsExactly(0, 1);
        NodeResult r = runSwitch("{\"property\":\"msg.n\",\"mode\":\"all\",\"rules\":[{\"op\":\"gt\",\"value\":100},{\"op\":\"else\"}]}", "{\"n\":5}");
        assertThat(r.outputs()).extracting(NodeResult.Output::port).containsExactly(1);
    }

    @Test
    void everyOperator() {
        record Case(String op, String value, String property, boolean expected) {}
        Case[] cases = {
                new Case("eq", "\"200\"", "200", true),
                new Case("eq", "\"a\"", "\"a\"", true),
                new Case("neq", "\"a\"", "\"b\"", true),
                new Case("lt", "5", "4", true),
                new Case("lte", "5", "5", true),
                new Case("gt", "5", "5", false),
                new Case("gte", "5", "5", true),
                new Case("gt", "\"b\"", "\"c\"", true),
                new Case("in", "[\"pix\",\"card\"]", "\"pix\"", true),
                new Case("in", "[1,2]", "3", false),
                new Case("contains", "\"ell\"", "\"hello\"", true),
                new Case("contains", "2", "[1,2]", true),
                new Case("contains", "\"id\"", "{\"id\":1}", true),
                new Case("regex", "\"^A\\\\d+$\"", "\"A123\"", true),
                new Case("regex", "\"^A\\\\d+$\"", "\"B1\"", false),
                new Case("isEmpty", null, "\"\"", true),
                new Case("isEmpty", null, "[]", true),
                new Case("isEmpty", null, "null", true),
                new Case("isNotEmpty", null, "{\"a\":1}", true),
                new Case("isType", "\"array\"", "[]", true),
                new Case("isType", "\"number\"", "\"1\"", false),
        };
        for (Case c : cases) {
            String rule = "{\"op\":\"" + c.op() + "\"" + (c.value() == null ? "" : ",\"value\":" + c.value()) + "}";
            NodeResult r = runSwitch("{\"property\":\"msg.v\",\"rules\":[" + rule + "]}", "{\"v\":" + c.property() + "}");
            assertThat(!r.outputs().isEmpty()).as(c.toString()).isEqualTo(c.expected());
        }
        NodeResult missing = runSwitch("{\"property\":\"msg.none\",\"rules\":[{\"op\":\"isEmpty\"}]}", "{}");
        assertThat(missing.outputs()).hasSize(1);
        NodeResult byExpression = runSwitch("{\"property\":\"msg.v\",\"rules\":[{\"op\":\"eq\",\"value\":\"{{msg.w}}\"}]}", "{\"v\":7,\"w\":7}");
        assertThat(byExpression.outputs()).hasSize(1);
    }

    @Test
    void switchValidation() {
        assertThat(sw.validate(json("{\"property\":\"msg.a\",\"rules\":[{\"op\":\"else\"},{\"op\":\"eq\",\"value\":1}]}")))
                .anyMatch(p -> p.contains("else must be the last rule"));
        assertThat(sw.validate(json("{\"property\":\"msg.a\",\"rules\":[{\"op\":\"between\",\"value\":1}]}")))
                .anyMatch(p -> p.contains("needs value and value2"));
        assertThat(sw.validate(json("{\"property\":\"msg.a\",\"rules\":[{\"op\":\"regex\",\"value\":\"(\"}]}")))
                .anyMatch(p -> p.contains("regex) is invalid"));
        assertThat(sw.validate(json("{\"property\":\"msg.a\",\"mode\":\"some\",\"rules\":[{\"op\":\"like\",\"value\":1}]}")))
                .anyMatch(p -> p.contains("mode")).anyMatch(p -> p.contains("'like' is unknown"));
        assertThat(sw.outputs(json("{\"rules\":[{},{},{}]}"))).isEqualTo(3);
    }

    @Test
    void toolOutputReturnsThePath() {
        assertThat(output.run(msg("{\"payload\":{\"status\":\"sent\"}}"), json("{}"), context("o")).result())
                .isEqualTo(json("{\"status\":\"sent\"}"));
        assertThat(output.run(msg("{\"payload\":1,\"x\":[2]}"), json("{\"path\":\"msg.x[0]\"}"), context("o")).result()).isEqualTo(json("2"));
        assertThat(output.run(msg("{}"), json("{}"), context("o")).result().isNull()).isTrue();
    }
}
