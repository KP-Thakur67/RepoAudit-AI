package com.repoaudit.api.queue;

import java.util.UUID;

public record ScanCreatedEvent(UUID scanId) {}