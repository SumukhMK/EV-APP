package com.evrental.scan;

import java.util.Set;

/** The form field keys a scan can pre-fill, which is also all {@code editedFields} may name. */
public final class ScanFields {

    public static final Set<String> KEYS = Set.of("name", "dateOfBirth", "gender", "permanentAddress",
            "aadhaarNumber", "aadhaarLast4", "chassisNumber", "registrationNumber");

    private ScanFields() {}
}
