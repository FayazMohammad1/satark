package satark;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import org.springframework.stereotype.Component;

interface EventPublisher {
    Runnable subscribe(UUID id, Consumer<UUID> listener);
    void publish(UUID id);
}

@Component
class LocalEvents implements EventPublisher {
    private final ConcurrentHashMap<UUID, CopyOnWriteArrayList<Consumer<UUID>>> listeners = new ConcurrentHashMap<>();
    public Runnable subscribe(UUID id, Consumer<UUID> listener) {
        listeners.compute(id, (k, list) -> {
            if (list == null) list = new CopyOnWriteArrayList<>();
            list.add(listener);
            return list;
        });
        return () -> listeners.computeIfPresent(id, (k, list) -> {
            list.remove(listener);
            return list.isEmpty() ? null : list;
        });
    }
    public void publish(UUID id) {
        var subscribers = listeners.get(id);
        if (subscribers != null) subscribers.forEach(listener -> listener.accept(id));
    }
}
