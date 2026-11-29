package com.repoaudit.api.queue;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class ScanQueueListener {

    private static final Logger logger = LoggerFactory.getLogger(ScanQueueListener.class);
    private final ScanQueue scanQueue;

    public ScanQueueListener(ScanQueue scanQueue) {
        this.scanQueue = scanQueue;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onScanCreated(ScanCreatedEvent event) {
        logger.info("Transaction committed. Enqueuing scanId {} into ScanQueue", event.scanId());
        scanQueue.enqueue(event.scanId());
    }
}