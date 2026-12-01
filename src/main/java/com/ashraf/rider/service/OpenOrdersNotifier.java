package com.ashraf.rider.service;

import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Map;

/**
 * Tells rider apps that the open-orders list changed (an order became claimable, was claimed, or
 * was cancelled). The message carries no order data, only "refetch now", so any signed-in
 * subscriber is fine. Sent after the surrounding transaction commits, so a refetch sees the change.
 */
@Component
public class OpenOrdersNotifier {

    public static final String TOPIC = "/topic/riders/open-orders";

    private final SimpMessagingTemplate messagingTemplate;

    public OpenOrdersNotifier(SimpMessagingTemplate messagingTemplate) {
        this.messagingTemplate = messagingTemplate;
    }

    public void changed() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    send();
                }
            });
        } else {
            send();
        }
    }

    private void send() {
        messagingTemplate.convertAndSend(TOPIC, (Object) Map.of("changed", true));
    }
}
