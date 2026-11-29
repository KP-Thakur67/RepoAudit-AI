package com.repoaudit.api.queue;

import com.repoaudit.shared.dto.ScanJobMessage;

public interface ScanQueueProducer {

    void enqueueScan(ScanJobMessage message);
}