package satark;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
class ConversationApi {
    private final Conversations conversations;
    private final EventPublisher events;
    private final Sessions sessions;
    private final Interventions actions;
    ConversationApi(Conversations conversations, EventPublisher events, Sessions sessions, Interventions actions) {
        this.conversations=conversations; this.events=events; this.sessions=sessions; this.actions=actions;
    }
    @GetMapping("/api/health") Map<String,String> health() { return Map.of("status","ok"); }
    @PostMapping("/api/conversations/import") Map<String,UUID> create(HttpServletRequest req,@RequestBody Upload upload) {
        return Map.of("id",conversations.create(upload,"upload",sessions.require(req,"citizen")));
    }
    @PostMapping("/api/conversations/{id}/analyze") Conversations.Analysis analyze(HttpServletRequest req,@PathVariable UUID id) {
        actions.owned(id,sessions.require(req,"citizen"));
        return conversations.analyze(id);
    }
    @GetMapping(value="/api/conversations/{id}/stream", produces=MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter stream(HttpServletRequest req,@PathVariable UUID id) {
        actions.owned(id,sessions.require(req,"citizen"));
        var emitter = new SseEmitter(180000L);
        var seen = new AtomicInteger(-1);
        java.util.function.Consumer<UUID> send = key -> {
            synchronized (seen) {
                try {
                    var state = conversations.snapshot(key);
                    int size = state.frames().size();
                    if (size > seen.get()) {
                        seen.set(size);
                        emitter.send(SseEmitter.event().id(""+size).data(state));
                    }
                    if (state.status().equals("complete")) emitter.complete();
                } catch (IOException | RuntimeException e) { emitter.completeWithError(e); }
            }
        };
        Runnable cancel = events.subscribe(id,send);
        emitter.onCompletion(cancel);
        emitter.onTimeout(() -> { cancel.run(); emitter.complete(); });
        emitter.onError(e -> cancel.run());
        send.accept(id);
        return emitter;
    }
}
