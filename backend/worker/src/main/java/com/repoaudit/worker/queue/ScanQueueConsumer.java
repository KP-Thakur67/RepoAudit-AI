package com.repoaudit.worker.queue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.repoaudit.worker.service.ScanWorkerService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.SmartLifecycle;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class ScanQueueConsumer implements SmartLifecycle {

    private static final Logger logger = LoggerFactory.getLogger(ScanQueueConsumer.class);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final ScanWorkerService scanWorkerService;
    private final String queueKey;
    private final int pollTimeoutSeconds;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private ExecutorService executorService;

    public ScanQueueConsumer(
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            ScanWorkerService scanWorkerService,
            @Value("${repoaudit.queue.scans-key:repoaudit:scans:queue}") String queueKey,
            @Value("${repoaudit.queue.poll-timeout-seconds:2}") int pollTimeoutSeconds) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.scanWorkerService = scanWorkerService;
        this.queueKey = queueKey;
        this.pollTimeoutSeconds = pollTimeoutSeconds;
    }

    @Override
    public void start() {
        if (running.compareAndSet(false, true)) {
            executorService = Executors.newSingleThreadExecutor(r -> {
                Thread thread = new Thread(r, "scan-queue-consumer");
                return thread;
            });
            executorService.submit(this::listen);
            logger.info("ScanQueueConsumer started. Listening on Redis queue key: '{}'", queueKey);
        }
    }

    @Override
    public void stop() {
        if (running.compareAndSet(true, false)) {
            logger.info("Stopping ScanQueueConsumer...");
            if (executorService != null) {
                executorService.shutdownNow();
                try {
                    if (!executorService.awaitTermination(3, TimeUnit.SECONDS)) {
                        logger.warn("ScanQueueConsumer executor did not terminate within timeout.");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            logger.info("ScanQueueConsumer stopped.");
        }
    }

    @Override
    public boolean isRunning() {
        return running.get();
    }

    private void listen() {
        while (running.get() && !Thread.currentThread().isInterrupted()) {
            try {
                String message = redisTemplate.opsForList().rightPop(
                        queueKey,
                        pollTimeoutSeconds,
                        TimeUnit.SECONDS
                );

                if (message != null && !message.isBlank()) {
                    handleMessage(message);
                }
            } catch (RedisConnectionFailureException e) {
                logger.warn(
                        "Redis connection unavailable on queue {}: {}. Retrying in 2 seconds...",
                        queueKey,
                        e.getMessage()
                );
                sleepQuietly(2000);
            } catch (Exception e) {
                if (running.get()) {
                    logger.error(
                            "Error polling Redis queue '{}': {}",
                            queueKey,
                            e.getMessage(),
                            e
                    );
                    sleepQuietly(1000);
                }
            }
        }
    }

    public void handleMessage(String message) {
        logger.info("Received message from queue '{}': {}", queueKey, message);

        UUID scanId = parseScanId(message);

        if (scanId != null) {
            scanWorkerService.processScan(scanId);
        } else {
            logger.warn("Discarding unparseable queue payload: {}", message);
        }
    }

    private UUID parseScanId(String message) {
        try {
            JsonNode rootNode = objectMapper.readTree(message);

            if (rootNode.has("scanId")) {
                return UUID.fromString(rootNode.get("scanId").asText());
            }
        } catch (Exception ignored) {
            // Fallback: check if raw message is a plain UUID string
        }

        try {
            return UUID.fromString(message.trim());
        } catch (IllegalArgumentException ex) {
            logger.error("Unable to parse scanId from queue message: {}", message);
            return null;
        }
    }

    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

}
