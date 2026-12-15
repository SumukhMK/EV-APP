package com.evrental.scan;

/**
 * 503: both file-scan slots are taken.
 *
 * <p>A file scan holds a decoded photo or PDF in memory, sized by whoever sent
 * it, so only a couple run at once. A third waits a few seconds and is then
 * asked to try again rather than queueing up memory behind the first two.
 */
public class ScanBusyException extends RuntimeException {

    public ScanBusyException() {
        super("Other documents are being read right now. Try again in a moment.");
    }
}
