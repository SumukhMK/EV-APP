package com.evrental.scan;

import java.time.LocalDate;

/**
 * What an Aadhaar QR says about its holder.
 *
 * <p>Every text field is null when the card left it blank. {@code aadhaarFull}
 * is only ever set from the old unsigned XML QR, which printed the whole
 * number; the Secure QR carries just the last four digits.
 *
 * @param gender M, F or T
 */
public record AadhaarQrData(
        QrKind kind,
        SignatureStatus signature,
        String name,
        LocalDate dateOfBirth,
        Integer yearOfBirth,
        String gender,
        String careOf,
        String house,
        String street,
        String landmark,
        String location,
        String vtc,
        String postOffice,
        String subDistrict,
        String district,
        String state,
        String pincode,
        String aadhaarLast4,
        String aadhaarFull) {

    /** Which of UIDAI's QR layouts the text was in. */
    public enum QrKind { SECURE_V1, SECURE_V2, OLD_XML }

    /**
     * Whether UIDAI vouches for the fields. NOT_VERIFIED still carries the
     * decoded fields: the clerk can use them as a typing aid, but should not
     * treat them as proof.
     */
    public enum SignatureStatus { VERIFIED, NOT_VERIFIED, NOT_SIGNED }

    /** Layout and signature only: every other component is the holder's data (C25). */
    @Override
    public String toString() {
        return "AadhaarQrData[kind=" + kind + ", signature=" + signature + "]";
    }
}
