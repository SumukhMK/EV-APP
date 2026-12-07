package com.evrental.scan;

import com.evrental.scan.AadhaarQrData.SignatureStatus;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The one response shape every scan returns, shared by the web form and the
 * phone app so both pre-fill the same way.
 *
 * @param signature null unless the source was an Aadhaar QR
 * @param fields keyed by form field name, in a stable order
 */
public record ScanResult(
        UUID scanId,
        ScanKind kind,
        ScanSource source,
        SignatureStatus signature,
        Map<String, ScanField> fields,
        List<ChassisCandidate> chassisCandidates,
        List<ScanWarning> warnings) {

    /** One pre-fillable value. */
    public record ScanField(String value, Confidence confidence, ScanSource source) {
        /** No value: it was read off a document (C25). */
        @Override
        public String toString() {
            return "ScanField[confidence=" + confidence + ", source=" + source + "]";
        }
    }

    /** Something the clerk should look at; {@code message} is shown as-is. */
    public record ScanWarning(String code, String field, String message) {}

    /** A possible chassis number with the reasons it may be wrong. */
    public record ChassisCandidate(String value, Confidence confidence, List<String> problems) {
        /** No value: it was read off a document (C25). */
        @Override
        public String toString() {
            return "ChassisCandidate[confidence=" + confidence + ", problems=" + problems + "]";
        }
    }

    /**
     * Field names, counts and warning codes only: the values were read off a
     * rider's or a bike's documents and must not reach a log line (C25).
     */
    @Override
    public String toString() {
        return "ScanResult[scanId=" + scanId + ", kind=" + kind + ", source=" + source
                + ", signature=" + signature
                + ", fields=" + (fields == null ? "[]" : fields.keySet())
                + ", chassisCandidates=" + (chassisCandidates == null ? 0 : chassisCandidates.size())
                + ", warnings=" + (warnings == null ? "[]" : warnings.stream().map(ScanWarning::code).toList())
                + "]";
    }

    public ScanResult withScanId(UUID id) {
        return new ScanResult(id, kind, source, signature, fields, chassisCandidates, warnings);
    }

    public ScanResult withWarning(ScanWarning w) {
        List<ScanWarning> all = new java.util.ArrayList<>(warnings);
        all.add(w);
        return new ScanResult(scanId, kind, source, signature, fields, chassisCandidates, all);
    }
}
