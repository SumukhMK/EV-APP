package com.evrental.scan;

import java.time.LocalDate;

/**
 * Fields read from an e-Aadhaar's text layer. Any may be null; a masked card
 * carries only the last four digits, so {@code aadhaarFull} is null then.
 */
public record EAadhaarText(
        String name,
        LocalDate dateOfBirth,
        String gender,
        String address,
        String aadhaarFull,
        String aadhaarLast4,
        boolean masked) {
}
