package com.callos.platform.events;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * Publishes domain business events synchronously onto Spring's transaction-bound event bus.
 */
@Component
public class SpringPlatformEventPublisher implements PlatformEventPublisher {

    private final ApplicationEventPublisher delegate;

    public SpringPlatformEventPublisher(ApplicationEventPublisher delegate) {
        this.delegate = delegate;
    }

    @Override
    public void publish(PlatformBusinessEvent event) {
        if (event != null) {
            delegate.publishEvent(event);
        }
    }
}
