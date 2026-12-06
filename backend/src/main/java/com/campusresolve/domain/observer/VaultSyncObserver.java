package com.campusresolve.domain.observer;

import com.campusresolve.security.EncryptedDataVaultService;
import org.springframework.stereotype.Component;

/**
 * Observer that automatically persists the encrypted AES-256-GCM local vault snapshot
 * whenever a complaint changes state (CO3 — Observer Pattern).
 */
@Component
public class VaultSyncObserver implements TicketLifecycleObserver {

    private final EncryptedDataVaultService vaultService;

    public VaultSyncObserver(EncryptedDataVaultService vaultService) {
        this.vaultService = vaultService;
    }

    @Override
    public void onTicketEvent(TicketLifecycleEvent event) {
        vaultService.syncToEncryptedFile();
    }
}
