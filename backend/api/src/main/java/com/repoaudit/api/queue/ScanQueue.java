package com.repoaudit.api.queue;

import java.util.UUID;

public interface ScanQueue {
    void enqueue(UUID scanId);
}