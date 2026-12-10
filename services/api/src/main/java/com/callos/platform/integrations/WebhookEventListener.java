package com.callos.platform.integrations;

import com.callos.platform.events.PlatformBusinessEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Listens transactionally to domain events and persists durable webhook outbox events
 * and queued deliveries before commit (INT-005).
 */
@Component
public class WebhookEventListener {

    private final WebhookDeliveryService deliveryService;

    public WebhookEventListener(WebhookDeliveryService deliveryService) {
        this.deliveryService = deliveryService;
    }

    @EventListener
    public void onBusinessEvent(PlatformBusinessEvent event) {
        deliveryService.recordBusinessEventAndEnqueueDeliveries(event);
    }
}
