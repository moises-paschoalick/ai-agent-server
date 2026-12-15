package ai.agent.flows;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;

/**
 * A path such as {@code msg.payload.items[0].name} or {@code env.STORE_URL}: a root, then fields after dots and
 * indexes in brackets. Field names may have {@code -} ({@code msg.headers.content-type}); a field with dots or
 * brackets is written quoted: {@code msg.headers["x.y"]}.
 */
public record MsgPath(String root, List<Object> segments) {

    public MsgPath {
        segments = List.copyOf(segments);
    }

    public static MsgPath parse(String text) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("empty path");
        }
        String s = text.strip();
        int i = 0;
        StringBuilder root = new StringBuilder();
        while (i < s.length() && isNameChar(s.charAt(i))) {
            root.append(s.charAt(i++));
        }
        if (root.isEmpty()) {
            throw new IllegalArgumentException("path '" + s + "' must start with a name");
        }
        List<Object> segments = new ArrayList<>();
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '.') {
                int start = ++i;
                while (i < s.length() && isNameChar(s.charAt(i))) {
                    i++;
                }
                if (i == start) {
                    throw new IllegalArgumentException("path '" + s + "' has an empty field at position " + start);
                }
                segments.add(s.substring(start, i));
            } else if (c == '[') {
                int close = s.indexOf(']', i);
                if (close < 0) {
                    throw new IllegalArgumentException("path '" + s + "' has an unclosed '['");
                }
                String inside = s.substring(i + 1, close).strip();
                if (inside.length() >= 2 && (inside.startsWith("\"") && inside.endsWith("\"") || inside.startsWith("'") && inside.endsWith("'"))) {
                    segments.add(inside.substring(1, inside.length() - 1));
                } else if (inside.matches("\\d{1,9}")) {
                    segments.add(Integer.parseInt(inside));
                } else {
                    throw new IllegalArgumentException("path '" + s + "' has an invalid index [" + inside + "]");
                }
                i = close + 1;
            } else {
                throw new IllegalArgumentException("path '" + s + "' has an unexpected '" + c + "' at position " + i);
            }
        }
        return new MsgPath(root.toString(), segments);
    }

    /** A path under {@code msg}; {@code allowRoot}: {@code msg} alone is accepted. */
    public static MsgPath parseMsg(String text, boolean allowRoot) {
        MsgPath path = parse(text);
        if (!path.root().equals("msg")) {
            throw new IllegalArgumentException("path '" + text.strip() + "' must start with 'msg'");
        }
        if (!allowRoot && path.segments().isEmpty()) {
            throw new IllegalArgumentException("path '" + text.strip() + "' must name a field of msg");
        }
        return path;
    }

    private static boolean isNameChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == '$';
    }

    /** The value under {@code node} (the root's value), or null when missing. */
    public JsonNode get(JsonNode node) {
        JsonNode current = node;
        for (Object segment : segments) {
            if (current == null) {
                return null;
            }
            current = segment instanceof Integer index
                    ? (current.isArray() ? current.get(index) : null)
                    : (current.isObject() ? current.get((String) segment) : null);
        }
        return current == null || current.isMissingNode() ? null : current;
    }

    /** Sets the value, creating the objects (and arrays, before an index) that are missing on the way. */
    public void set(ObjectNode msg, JsonNode value) {
        if (segments.isEmpty()) {
            throw new NodeFailure("cannot replace msg itself");
        }
        JsonNode parent = msg;
        for (int i = 0; i < segments.size() - 1; i++) {
            Object segment = segments.get(i);
            Object next = segments.get(i + 1);
            JsonNode child = child(parent, segment);
            if (child == null || !child.isContainer()) {
                child = next instanceof Integer ? JsonNodeFactory.instance.arrayNode() : JsonNodeFactory.instance.objectNode();
                put(parent, segment, child);
            }
            parent = child;
        }
        put(parent, segments.getLast(), value);
    }

    public void remove(ObjectNode msg) {
        if (segments.isEmpty()) {
            throw new NodeFailure("cannot remove msg itself");
        }
        JsonNode parent = new MsgPath(root, segments.subList(0, segments.size() - 1)).get(msg);
        Object last = segments.getLast();
        if (parent instanceof ObjectNode object && last instanceof String field) {
            object.remove(field);
        } else if (parent instanceof ArrayNode array && last instanceof Integer index && index < array.size()) {
            array.remove(index);
        }
    }

    private static JsonNode child(JsonNode parent, Object segment) {
        return segment instanceof Integer index ? (parent.isArray() ? parent.get(index) : null) : parent.get((String) segment);
    }

    private void put(JsonNode parent, Object segment, JsonNode value) {
        if (segment instanceof Integer index) {
            if (!(parent instanceof ArrayNode array)) {
                throw new NodeFailure("cannot set index [" + index + "] of " + this + ": not a list");
            }
            if (index < array.size()) {
                array.set(index, value);
            } else if (index == array.size()) {
                array.add(value);
            } else {
                throw new NodeFailure("cannot set index [" + index + "] of a list with " + array.size() + " item(s) in " + this);
            }
        } else {
            if (!(parent instanceof ObjectNode object)) {
                throw new NodeFailure("cannot set field '" + segment + "' in " + this + ": not an object");
            }
            object.set((String) segment, value);
        }
    }

    @Override
    public String toString() {
        StringBuilder s = new StringBuilder(root);
        for (Object segment : segments) {
            if (segment instanceof Integer index) {
                s.append('[').append(index).append(']');
            } else if (((String) segment).chars().allMatch(c -> isNameChar((char) c))) {
                s.append('.').append(segment);
            } else {
                s.append("[\"").append(segment).append("\"]");
            }
        }
        return s.toString();
    }
}
