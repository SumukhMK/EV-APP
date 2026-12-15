package com.evrental.scan.store;

import java.net.URL;
import java.time.Duration;

/**
 * Where masked document copies are kept: a private bucket, never public.
 *
 * <p>Only masked images reach it (C26); a copy is read back through a
 * short-lived signed link, not streamed through this server.
 */
public interface DocumentStore {

    /** Whether this deployment keeps copies at all. */
    boolean enabled();

    /** Stores a JPEG under {@code key}, encrypted at rest by the store (SSE AES256). */
    void put(String key, byte[] jpeg);

    /** A link that reads {@code key} for {@code ttl}, then stops working. */
    URL presignedGet(String key, Duration ttl);

    /** Removes {@code key}; removing one that is already gone is not an error. */
    void delete(String key);
}
