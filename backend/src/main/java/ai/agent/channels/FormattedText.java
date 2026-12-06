package ai.agent.channels;

import ai.agent.channels.telegram.TelegramClient.Entity;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Block;
import org.commonmark.node.BlockQuote;
import org.commonmark.node.BulletList;
import org.commonmark.node.Code;
import org.commonmark.node.Emphasis;
import org.commonmark.node.FencedCodeBlock;
import org.commonmark.node.HardLineBreak;
import org.commonmark.node.Heading;
import org.commonmark.node.HtmlInline;
import org.commonmark.node.Image;
import org.commonmark.node.Link;
import org.commonmark.node.ListBlock;
import org.commonmark.node.ListItem;
import org.commonmark.node.Node;
import org.commonmark.node.OrderedList;
import org.commonmark.node.Paragraph;
import org.commonmark.node.SoftLineBreak;
import org.commonmark.node.StrongEmphasis;
import org.commonmark.node.Text;
import org.commonmark.node.ThematicBreak;
import org.commonmark.parser.IncludeSourceSpans;
import org.commonmark.parser.Parser;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** A text and its Telegram formatting. */
record FormattedText(String text, List<Entity> entities) {

    // Without indented code and HTML blocks: in an answer, those are just text
    private static final Parser PARSER = Parser.builder()
            .enabledBlockTypes(Set.of(Heading.class, FencedCodeBlock.class, ListBlock.class, BlockQuote.class, ThematicBreak.class))
            .includeSourceSpans(IncludeSourceSpans.BLOCKS)
            .build();

    static FormattedText plain(String text) {
        return new FormattedText(text, List.of());
    }

    /** What Telegram cannot format (tables, for example) stays as it was written. */
    static FormattedText ofMarkdown(String markdown) {
        Renderer renderer = new Renderer();
        PARSER.parse(markdown).accept(renderer);
        String text = renderer.out.toString();
        return text.isBlank() ? plain(markdown) : new FormattedText(text, List.copyOf(renderer.entities));
    }

    /** Pieces of at most {@code max} characters; formatting cut by a piece goes on in the next one. */
    List<FormattedText> split(int max) {
        return TextParts.ranges(text, max).stream().map(r -> {
            List<Entity> inside = new ArrayList<>();
            for (Entity e : entities) {
                int start = Math.max(e.offset(), r.start());
                int end = Math.min(e.offset() + e.length(), r.end());
                if (start < end) {
                    inside.add(new Entity(e.type(), start - r.start(), end - start, e.url(), e.language()));
                }
            }
            return new FormattedText(text.substring(r.start(), r.end()), inside);
        }).toList();
    }

    private static final class Renderer extends AbstractVisitor {

        private final StringBuilder out = new StringBuilder();
        private final List<Entity> entities = new ArrayList<>();
        private int listDepth;

        private void format(String type, String url, String language, Runnable content) {
            int start = out.length();
            int at = entities.size();
            content.run();
            if (out.length() > start) {
                entities.add(at, new Entity(type, start, out.length() - start, url, language));
            }
        }

        /** Starts a block in a new line, with the blank line the original had. */
        private void startBlock(Block block) {
            Node previous = block.getPrevious();
            if (previous == null) {
                return;
            }
            out.append('\n');
            if (firstLine(block) - lastLine(previous) > 1) {
                out.append('\n');
            }
            if (block.getParent() instanceof ListItem) {
                out.append("  ".repeat(block instanceof ListBlock ? 0 : listDepth));
            }
        }

        private static int firstLine(Node node) {
            return node.getSourceSpans().isEmpty() ? 0 : node.getSourceSpans().getFirst().getLineIndex();
        }

        private static int lastLine(Node node) {
            return node.getSourceSpans().isEmpty() ? 0 : node.getSourceSpans().getLast().getLineIndex();
        }

        @Override
        public void visit(Paragraph paragraph) {
            startBlock(paragraph);
            visitChildren(paragraph);
        }

        @Override
        public void visit(Heading heading) {
            startBlock(heading);
            format("bold", null, null, () -> visitChildren(heading));
        }

        @Override
        public void visit(ThematicBreak line) {
            startBlock(line);
            out.append("———");
        }

        @Override
        public void visit(BlockQuote quote) {
            startBlock(quote);
            // Telegram has no quote inside another
            for (Node parent = quote.getParent(); parent != null; parent = parent.getParent()) {
                if (parent instanceof BlockQuote) {
                    visitChildren(quote);
                    return;
                }
            }
            format("blockquote", null, null, () -> visitChildren(quote));
        }

        @Override
        public void visit(FencedCodeBlock code) {
            startBlock(code);
            String info = code.getInfo() == null ? "" : code.getInfo().strip();
            format("pre", null, info.isEmpty() ? null : info.split("\\s+")[0], () -> out.append(code.getLiteral().stripTrailing()));
        }

        @Override
        public void visit(BulletList list) {
            visitList(list);
        }

        @Override
        public void visit(OrderedList list) {
            visitList(list);
        }

        private void visitList(ListBlock list) {
            startBlock(list);
            listDepth++;
            visitChildren(list);
            listDepth--;
        }

        @Override
        public void visit(ListItem item) {
            startBlock(item);
            out.append("  ".repeat(listDepth - 1));
            if (item.getParent() instanceof OrderedList list) {
                int number = list.getMarkerStartNumber() == null ? 1 : list.getMarkerStartNumber();
                for (Node n = item.getPrevious(); n != null; n = n.getPrevious()) {
                    number++;
                }
                out.append(number).append(". ");
            } else {
                out.append("• ");
            }
            visitChildren(item);
        }

        @Override
        public void visit(StrongEmphasis strong) {
            format("bold", null, null, () -> visitChildren(strong));
        }

        @Override
        public void visit(Emphasis emphasis) {
            format("italic", null, null, () -> visitChildren(emphasis));
        }

        @Override
        public void visit(Code code) {
            format("code", null, null, () -> out.append(code.getLiteral()));
        }

        @Override
        public void visit(Link link) {
            link(link, link.getDestination());
        }

        @Override
        public void visit(Image image) {
            link(image, image.getDestination());
        }

        private void link(Node node, String url) {
            if (url.matches("(?i)https?://\\S+")) {
                int start = out.length();
                format("text_link", url, null, () -> visitChildren(node));
                if (out.length() == start) {
                    out.append(url);
                }
            } else {
                visitChildren(node);
                out.append(" (").append(url).append(')');
            }
        }

        @Override
        public void visit(Text text) {
            out.append(text.getLiteral());
        }

        @Override
        public void visit(HtmlInline html) {
            out.append(html.getLiteral());
        }

        @Override
        public void visit(SoftLineBreak line) {
            out.append('\n');
        }

        @Override
        public void visit(HardLineBreak line) {
            out.append('\n');
        }
    }
}
