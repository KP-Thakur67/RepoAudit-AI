package com.repoaudit.api.queue;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.repoaudit.shared.dto.ScanJobMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.UUID;

@Component
public class RedisScanQueue implements ScanQueue {

    private static final Logger logger = LoggerFactory.getLogger(RedisScanQueue.class);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final String queueKey;

    public RedisScanQueue(
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            @Value("${repoaudit.queue.scans-key:repoaudit:scans:queue}") String queueKey) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.queueKey = queueKey;
    }

    @Override
    public void enqueue(UUID scanId) {
        Objects.requireNonNull(scanId, "scanId must not be null");
        try {
            ScanJobMessage jobMessage = new ScanJobMessage(scanId);
            String payload = objectMapper.writeValueAsString(jobMessage);
            redisTemplate.opsForList().leftPush(queueKey, payload);
            logger.info("Successfully enqueued scan job to Redis key '{}': {}", queueKey, payload);
        } catch (JsonProcessingException e) {
            logger.error("Failed to serialize scan job message for scanId: {}", scanId, e);
            throw new IllegalStateException("Failed to serialize scan job message for scanId: " + scanId, e);
        }
    }
}