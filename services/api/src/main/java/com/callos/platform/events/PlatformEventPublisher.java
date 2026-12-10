package com.callos.platform.events;

/**
 * Decouples business modules from webhook/integration outbox consumers.
 */
@FunctionalInterface
public interface PlatformEventPublisher {

    void publish(PlatformBusinessEvent event);

    static PlatformEventPublisher noop() {
        return event -> {};
    }
}
