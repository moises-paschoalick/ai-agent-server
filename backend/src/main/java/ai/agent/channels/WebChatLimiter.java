package ai.agent.channels;

import ai.agent.errors.RateLimitedException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sliding-window limits of the web chat, in this process's memory (one instance; several would each count their own).
 * A request counts in every window it checks only when it passes all of them, so a refused request does not use
 * the visitor's quota. Windows without recent requests are dropped every few minutes.
 */
@Component
public class WebChatLimiter {

    private static final Duration MINUTE = Duration.ofMinutes(1);
    private static final Duration HOUR = Duration.ofHours(1);
    private static final Duration DAY = Duration.ofDays(1);

    /** One rule: at most {@code limit} requests per {@code window} for {@code key}. */
    record Rule(String key, int limit, Duration window, String message) {}

    private final Map<String, Deque<Long>> windows = new ConcurrentHashMap<>();
    private final Clock clock;
    private final int perMinutePerIp;
    private final int perHourPerVisitor;
    private final int perDayPerChannel;
    private final int visitorsPerHourPerIp;

    public WebChatLimiter(Clock clock,
                          @Value("${agent.web-chat.messages-per-minute-per-ip:10}") int perMinutePerIp,
                          @Value("${agent.web-chat.messages-per-hour-per-visitor:30}") int perHourPerVisitor,
                          @Value("${agent.web-chat.messages-per-day-per-channel:1000}") int perDayPerChannel,
                          @Value("${agent.web-chat.visitors-per-hour-per-ip:20}") int visitorsPerHourPerIp) {
        this.clock = clock;
        this.perMinutePerIp = perMinutePerIp;
        this.perHourPerVisitor = perHourPerVisitor;
        this.perDayPerChannel = perDayPerChannel;
        this.visitorsPerHourPerIp = visitorsPerHourPerIp;
    }

    /** A message: per IP, per visitor and per channel, with the channel's own limits when it has them. */
    public void message(Channel channel, String visitorId, String ip) {
        WebSettings web = channel.web();
        acquire(List.of(
                new Rule("ip:" + channel.id() + ":" + ip, or(web.messagesPerMinutePerIp(), perMinutePerIp), MINUTE,
                        "Too many messages from this network. Wait a minute."),
                new Rule("visitor:" + channel.id() + ":" + visitorId, or(web.messagesPerHourPerVisitor(), perHourPerVisitor), HOUR,
                        "You have sent many messages. Try again later."),
                new Rule("channel:" + channel.id(), or(web.messagesPerDay(), perDayPerChannel), DAY,
                        "This chat has reached its limit for today. Try again tomorrow.")));
    }

    /** A new visitor, per IP: keeps a script from getting a new visitor quota for every message. */
    public void visitor(Channel channel, String ip) {
        acquire(List.of(new Rule("visitors:" + channel.id() + ":" + ip, visitorsPerHourPerIp, HOUR,
                "Too many new conversations from this network. Try again later.")));
    }

    synchronized void acquire(List<Rule> rules) {
        long now = clock.millis();
        for (Rule rule : rules) {
            Deque<Long> times = windows.computeIfAbsent(rule.key(), k -> new ArrayDeque<>());
            trim(times, now - rule.window().toMillis());
            if (times.size() >= rule.limit()) {
                long retryAfter = Math.max(1, (times.peekFirst() + rule.window().toMillis() - now + 999) / 1000);
                throw new RateLimitedException(rule.message(), retryAfter);
            }
        }
        for (Rule rule : rules) {
            windows.get(rule.key()).addLast(now);
        }
    }

    /** Drops the windows with nothing in the last day (the longest window). */
    @Scheduled(fixedDelayString = "${agent.web-chat.cleanup-every:5m}")
    public synchronized void cleanup() {
        long oldest = clock.millis() - DAY.toMillis();
        windows.values().forEach(times -> trim(times, oldest));
        windows.values().removeIf(Deque::isEmpty);
    }

    synchronized int size() {
        return windows.size();
    }

    private static void trim(Deque<Long> times, long before) {
        while (!times.isEmpty() && times.peekFirst() <= before) {
            times.pollFirst();
        }
    }

    private static int or(Integer channelLimit, int byDefault) {
        return channelLimit != null ? channelLimit : byDefault;
    }
}
