package satark;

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
    ConversationApi(Conversations conversations, EventPublisher events) {
        this.conversations=conversations; this.events=events;
    }
    @GetMapping("/api/health") Map<String,String> health() { return Map.of("status","ok"); }
    @PostMapping("/api/conversations/import") Map<String,UUID> create(@RequestBody Upload upload) {
        return Map.of("id",conversations.create(upload,"upload"));
    }
    @PostMapping("/api/conversations/{id}/analyze") Conversations.Analysis analyze(@PathVariable UUID id) {
        return conversations.analyze(id);
    }
    @GetMapping(value="/api/conversations/{id}/stream", produces=MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter stream(@PathVariable UUID id) {
        conversations.snapshot(id);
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
