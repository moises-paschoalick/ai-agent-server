package ai.agent.knowledge;

import ai.agent.errors.ValidationException;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The video a file comes from. Only the id is taken from the link a person sends, which is never opened.
 * {@code language}: the caption asked for, or null; {@code runId}: the request already made for the text, or null.
 */
public record YoutubeVideo(String id, String language, String runId) {

    static final String PARAM = "youtube_url";

    private static final Set<String> HOSTS = Set.of("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com");
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{11}");
    private static final Pattern PATH = Pattern.compile("/(?:shorts|live|embed)/([^/]+)/?");
    private static final Pattern IN_QUERY = Pattern.compile("(?:^|&)v=([^&]*)");
    private static final Pattern LANGUAGE = Pattern.compile("[A-Za-z]{2,3}(?:-[A-Za-z0-9]{2,8})*");

    /** 400 when the link is not of one video, or the language is not a code. */
    static YoutubeVideo of(String link, String language) {
        String code = language == null || language.isBlank() ? null : language.strip();
        if (code != null && !LANGUAGE.matcher(code).matches()) {
            throw new ValidationException("language must be a code such as en or pt-BR", "language");
        }
        String id = id(link == null ? "" : link.strip());
        if (id == null || !ID.matcher(id).matches()) {
            throw new ValidationException("Send the link of one YouTube video, such as https://www.youtube.com/watch?v=VIDEO_ID. "
                    + "Playlists, channels and other sites are not accepted.", PARAM);
        }
        return new YoutubeVideo(id, code, null);
    }

    public String url() {
        return url(id);
    }

    static String url(String id) {
        return "https://www.youtube.com/watch?v=" + id;
    }

    /** The name of the document until the title is known. */
    String provisionalName() {
        return "YouTube " + id;
    }

    private static String id(String link) {
        URI uri;
        try {
            uri = new URI(link.contains("://") ? link : "https://" + link);
        } catch (URISyntaxException e) {
            return null;
        }
        String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
        if (uri.getHost() == null || uri.getUserInfo() != null || !scheme.equals("https") && !scheme.equals("http")) {
            return null;
        }
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        String path = uri.getPath();
        if (host.equals("youtu.be")) {
            return path.replaceAll("^/|/$", "");
        }
        if (!HOSTS.contains(host)) {
            return null;
        }
        if (path.equals("/watch") || path.equals("/watch/")) {
            Matcher video = IN_QUERY.matcher(uri.getRawQuery() == null ? "" : uri.getRawQuery());
            return video.find() ? video.group(1) : null;
        }
        Matcher video = PATH.matcher(path);
        return video.matches() ? video.group(1) : null;
    }
}
