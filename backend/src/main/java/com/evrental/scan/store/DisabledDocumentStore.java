package com.evrental.scan.store;

import java.net.URL;
import java.time.Duration;

/**
 * The default: no copies are kept. The scan service checks {@link #enabled()}
 * first, so reaching any other method is a bug, and it fails loudly rather
 * than pretending a copy was stored.
 */
public class DisabledDocumentStore implements DocumentStore {

    @Override
    public boolean enabled() {
        return false;
    }

    @Override
    public void put(String key, byte[] jpeg) {
        throw new IllegalStateException("Document storage is switched off");
    }

    @Override
    public URL presignedGet(String key, Duration ttl) {
        throw new IllegalStateException("Document storage is switched off");
    }

    @Override
    public void delete(String key) {
        throw new IllegalStateException("Document storage is switched off");
    }
}
