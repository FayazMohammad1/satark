package satark;

import io.github.bucket4j.Bucket;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.time.Duration;
import java.util.*;
import org.slf4j.*;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

interface RateLimiter { boolean allow(String key); }

@Component
class LocalLimiter implements RateLimiter {
    private final Map<String, Bucket> buckets = new LinkedHashMap<>(256, .75f, true);
    public synchronized boolean allow(String key) {
        Bucket b = buckets.computeIfAbsent(key, k -> Bucket.builder().addLimit(limit ->
            limit.capacity(40).refillGreedy(40, Duration.ofMinutes(1))).build());
        if (buckets.size() > 4096) buckets.remove(buckets.keySet().iterator().next());
        return b.tryConsume(1);
    }
}

@Component
class RequestFilter extends OncePerRequestFilter {
    private static final Logger LOG = LoggerFactory.getLogger(RequestFilter.class);
    private final RateLimiter limiter;
    private final Sessions sessions;
    RequestFilter(RateLimiter limiter, Sessions sessions) { this.limiter = limiter; this.sessions = sessions; }

    private String bucketKey(HttpServletRequest req) {
        if (req.getRequestURI().equals("/api/mobile/signals")) return "mobile:" + req.getRemoteAddr();
        if (req.getCookies() != null && !req.getRequestURI().equals("/api/session/login")) {
            try { return "account:" + sessions.account(req).username(); }
            catch (org.springframework.web.server.ResponseStatusException ignored) { /* Use the anonymous IP quota. */ }
        }
        return "peer:" + req.getRemoteAddr();
    }

    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws IOException, ServletException {
        String value = req.getHeader("X-Request-Id");
        String id;
        try { id = UUID.fromString(Objects.requireNonNull(value)).toString(); }
        catch (RuntimeException invalid) { id = UUID.randomUUID().toString(); }
        res.setHeader("X-Request-Id", id);
        try (var ignored = MDC.putCloseable("request_id", id)) {
            if (req.getContentLengthLong() > 8_100_000) res.sendError(413);
            else if (!req.getRequestURI().equals("/api/health") && !limiter.allow(bucketKey(req))) {
                res.setHeader("Retry-After", "60");
                res.sendError(429);
            } else chain.doFilter(req, res);
            LOG.info("HTTP {} {}", req.getMethod(), res.getStatus());
        }
    }
}
