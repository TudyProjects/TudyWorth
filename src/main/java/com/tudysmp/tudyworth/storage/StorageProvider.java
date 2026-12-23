package com.tudysmp.tudyworth.storage;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface StorageProvider {

    CompletableFuture<Void> init();

    CompletableFuture<Map<UUID, Boolean>> loadAllDisplayStates();

    CompletableFuture<Void> saveDisplayState(UUID uuid, boolean enabled);

    void shutdown();
}
