package com.evrental.scan;

/** What the scan screens may offer on this deployment. */
public record CapabilitiesResponse(boolean ocr, boolean storage) {
}
