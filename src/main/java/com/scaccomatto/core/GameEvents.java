package com.scaccomatto.core;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/** Where a board announces its {@link GameEvent}s; anyone can listen. */
public final class GameEvents {
    private final List<Consumer<GameEvent>> listeners = new CopyOnWriteArrayList<>();

    public void listen(Consumer<GameEvent> listener) {
        listeners.add(listener);
    }

    public void stopListening(Consumer<GameEvent> listener) {
        listeners.remove(listener);
    }

    public void publish(GameEvent event) {
        for (Consumer<GameEvent> l : listeners) l.accept(event);
    }
}
