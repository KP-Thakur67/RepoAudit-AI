package com.repoaudit.worker.queue;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.UUID;
import com.repoaudit.worker.service.ScanWorkerService;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class ScanQueueConsumerTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ScanWorkerService scanWorkerService;

    private ScanQueueConsumer consumer;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        consumer = new ScanQueueConsumer(redisTemplate, objectMapper, scanWorkerService, "repoaudit:scans:queue", 1);
    }

    @Test
    @DisplayName("handleMessage successfully parses JSON message and triggers worker processing")
    void shouldParseJsonMessageAndProcess() {
        UUID scanId = UUID.randomUUID();
        String jsonMessage = "{\"scanId\":\"" + scanId + "\"}";

        consumer.handleMessage(jsonMessage);

        verify(scanWorkerService, times(1)).processScan(scanId);
    }

    @Test
    @DisplayName("handleMessage successfully falls back to raw UUID string payload")
    void shouldParseRawUuidStringAndProcess() {
        UUID scanId = UUID.randomUUID();

        consumer.handleMessage(scanId.toString());

        verify(scanWorkerService, times(1)).processScan(scanId);
    }

    @Test
    @DisplayName("handleMessage ignores completely malformed messages without throwing")
    void shouldHandleMalformedMessageGracefully() {
        consumer.handleMessage("invalid-not-a-uuid-or-json");

        verify(scanWorkerService, never()).processScan(any(UUID.class));
    }
}