package com.evrental.scan;

import java.util.List;

/**
 * The outcome of {@link ChassisNumber#check}: the cleaned value, whether
 * cleaning changed what was given, and problem codes (empty when clean).
 */
public record ChassisCheck(String value, boolean changed, List<String> problems) {

    /** No value: it was typed or read off a document (C25). */
    @Override
    public String toString() {
        return "ChassisCheck[changed=" + changed + ", problems=" + problems + "]";
    }
}
