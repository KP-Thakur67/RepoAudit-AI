package com.repoaudit.api.queue;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.ListOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RedisScanQueueTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ListOperations<String, String> listOperations;

    private ObjectMapper objectMapper;
    private RedisScanQueue redisScanQueue;

    private static final String TEST_QUEUE_KEY = "repoaudit:scans:queue";

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        redisScanQueue = new RedisScanQueue(redisTemplate, objectMapper, TEST_QUEUE_KEY);
    }

    @Test
    @DisplayName("enqueue correctly serializes JSON payload and pushes to Redis list")
    void shouldEnqueueJsonPayload() {
        when(redisTemplate.opsForList()).thenReturn(listOperations);
        UUID scanId = UUID.randomUUID();

        redisScanQueue.enqueue(scanId);

        ArgumentCaptor<String> payloadCaptor = ArgumentCaptor.forClass(String.class);
        verify(listOperations).leftPush(eq(TEST_QUEUE_KEY), payloadCaptor.capture());

        String capturedPayload = payloadCaptor.getValue();
        assertNotNull(capturedPayload);
        assertTrue(capturedPayload.contains("\"scanId\":\"" + scanId + "\""));
    }

    @Test
    @DisplayName("enqueue throws NullPointerException when scanId is null")
    void shouldThrowWhenScanIdIsNull() {
        assertThrows(NullPointerException.class, () -> redisScanQueue.enqueue(null));
    }
}