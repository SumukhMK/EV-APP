package com.evrental.common;

import com.evrental.scan.PdfPasswordException;
import com.evrental.scan.ScanBusyException;
import com.evrental.scan.UnsupportedDocumentException;
import com.evrental.scan.ocr.OcrBusyException;
import com.evrental.vehicle.ImportBusyException;
import com.evrental.vehicle.ImportFileException;
import java.util.Comparator;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Every failure leaves through here, so the UI only ever has one error shape to
 * handle. Nothing else in the codebase should build an error body by hand.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * What to tell the operator for each document the scan refuses. The
     * exceptions carry only a code (nothing read from the file), so the
     * wording lives here; an unknown code reads as an unsupported file.
     */
    private static final Map<String, String> DOCUMENT_MESSAGES = Map.of(
            UnsupportedDocumentException.HEIC_NOT_SUPPORTED,
            "This photo is in HEIC format. Take it as JPEG, or upload a screenshot.",
            UnsupportedDocumentException.UNSUPPORTED_FILE, "Upload a JPG, PNG or PDF.",
            UnsupportedDocumentException.PHOTO_ONLY, "Upload a photo (JPG or PNG).",
            UnsupportedDocumentException.IMAGE_TOO_LARGE, "This image is too large. Use a normal phone photo.",
            UnsupportedDocumentException.PDF_TOO_LARGE,
            "This PDF is too large. Upload the e-Aadhaar PDF downloaded from UIDAI.",
            UnsupportedDocumentException.PDF_TOO_MANY_PAGES, "Upload the e-Aadhaar PDF (2 pages at most).",
            PdfPasswordException.PDF_PASSWORD_REQUIRED,
            "This PDF is locked. Enter its password: first 4 letters of the name in capitals and the year "
                    + "of birth, e.g. RAVI1994.",
            PdfPasswordException.PDF_PASSWORD_WRONG, "That password didn't open the PDF.");

    @ExceptionHandler(UnauthorizedException.class)
    public ResponseEntity<ApiErrorResponse> unauthorized(UnauthorizedException ex) {
        return body(HttpStatus.UNAUTHORIZED, ex.getMessage(), null);
    }

    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<ApiErrorResponse> notFound(NotFoundException ex) {
        return body(HttpStatus.NOT_FOUND, ex.getMessage(), null);
    }

    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<ApiErrorResponse> conflict(ConflictException ex) {
        return body(HttpStatus.CONFLICT, ex.getMessage(), ex.field(), ex.details());
    }

    /**
     * The unique indexes, when a pre-insert check lost a race with another
     * request. Rare, and correct -- the index is the real guarantee and the
     * check is only there to name the field -- but the caller must still get a
     * 409 rather than the catch-all's 500.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiErrorResponse> dataIntegrity(DataIntegrityViolationException ex) {
        log.warn("Constraint violation surfaced to the caller", ex);
        return body(HttpStatus.CONFLICT, "That value is already in use", null);
    }

    @ExceptionHandler(ValidationException.class)
    public ResponseEntity<ApiErrorResponse> validation(ValidationException ex) {
        return body(HttpStatus.UNPROCESSABLE_CONTENT, ex.getMessage(), ex.field(), ex.details());
    }

    /**
     * A whole upload that cannot be used. Same 422 as any validation
     * failure, with the facts behind the sentence attached so the screen can
     * list the missing columns next to the ones it found.
     */
    @ExceptionHandler(ImportFileException.class)
    public ResponseEntity<ApiErrorResponse> importFile(ImportFileException ex) {
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT).body(new ApiErrorResponse(
                ex.getMessage(), HttpStatus.UNPROCESSABLE_CONTENT.value(), ex.field(),
                ex.details().isEmpty() ? null : ex.details()));
    }

    /**
     * An upload over {@code spring.servlet.multipart.max-file-size}. The
     * container rejects it before the controller runs, so without this the
     * catch-all turned a 10 MB spreadsheet into "Something went wrong". The
     * limit is read off the exception rather than repeated here, so the
     * sentence and application.yml cannot disagree.
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiErrorResponse> tooLarge(MaxUploadSizeExceededException ex) {
        long max = ex.getMaxUploadSize();
        String message = max > 0
                ? "The file is larger than " + (max / (1024 * 1024)) + " MB. Split it into smaller files."
                : "The file is too large. Split it into smaller files.";
        return body(HttpStatus.CONTENT_TOO_LARGE, message, "file");
    }

    /** The import's parse slots are all taken. Temporary by definition, so 503 and not 429. */
    @ExceptionHandler(ImportBusyException.class)
    public ResponseEntity<ApiErrorResponse> importBusy(ImportBusyException ex) {
        return body(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage(), "file");
    }

    /** The scan's file slots are all taken. Temporary, like {@link #importBusy}. */
    @ExceptionHandler(ScanBusyException.class)
    public ResponseEntity<ApiErrorResponse> scanBusy(ScanBusyException ex) {
        return body(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage(), "file");
    }

    /** The OCR slot stayed taken. Temporary, like {@link #scanBusy}. */
    @ExceptionHandler(OcrBusyException.class)
    public ResponseEntity<ApiErrorResponse> ocrBusy(OcrBusyException ex) {
        return body(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage(), "file");
    }

    /** An upload the scan cannot read. {@code details.code} lets the screen pick its own help. */
    @ExceptionHandler(UnsupportedDocumentException.class)
    public ResponseEntity<ApiErrorResponse> unsupportedDocument(UnsupportedDocumentException ex) {
        return documentRefused(ex.code(), "file");
    }

    /** A locked PDF. The password the caller sent is never part of the answer. */
    @ExceptionHandler(PdfPasswordException.class)
    public ResponseEntity<ApiErrorResponse> pdfPassword(PdfPasswordException ex) {
        return documentRefused(ex.code(), "password");
    }

    private ResponseEntity<ApiErrorResponse> documentRefused(String code, String field) {
        String message = DOCUMENT_MESSAGES.getOrDefault(code,
                DOCUMENT_MESSAGES.get(UnsupportedDocumentException.UNSUPPORTED_FILE));
        return body(HttpStatus.UNPROCESSABLE_CONTENT, message, field, Map.of("code", code));
    }

    /** A multipart request with no {@code file} part: the form was submitted empty. */
    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<ApiErrorResponse> missingPart(MissingServletRequestPartException ex) {
        return body(HttpStatus.BAD_REQUEST, "Choose a file to upload", ex.getRequestPartName());
    }

    /**
     * An upload endpoint called without a multipart body at all (JSON, or
     * nothing). Same answer as a form sent without its file; the more
     * specific {@link MaxUploadSizeExceededException} keeps its own handler.
     */
    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<ApiErrorResponse> notMultipart(MultipartException ex) {
        return body(HttpStatus.BAD_REQUEST, "Choose a file to upload", "file");
    }

    /**
     * Bean validation on a @RequestBody. The first failing field wins — the
     * form shows one message per input. Violation order is not guaranteed by
     * the validator, so sort by field name: the response is deterministic and
     * the same field is reported no matter which JVM or validator version runs.
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> beanValidation(MethodArgumentNotValidException ex) {
        FieldError first = ex.getBindingResult().getFieldErrors().stream()
                .min(Comparator.comparing(FieldError::getField))
                .orElse(null);
        String field = first == null ? null : first.getField();
        String message = first == null ? "Invalid request" : first.getDefaultMessage();
        return body(HttpStatus.UNPROCESSABLE_CONTENT, message, field);
    }

    /**
     * A URL nobody handles. Spring Boot 3.2+ raises this rather than returning
     * 404 itself, so without this method the catch-all below turns every typo
     * in a URL into a 500 — which reads as "the server is broken" when the
     * truth is "no such endpoint", and hides real routing mistakes.
     */
    @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
    public ResponseEntity<ApiErrorResponse> noHandler(Exception ex) {
        return body(HttpStatus.NOT_FOUND, "No such endpoint", null);
    }

    /** Right URL, wrong verb — a GET where the endpoint only takes POST. */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiErrorResponse> wrongMethod(HttpRequestMethodNotSupportedException ex) {
        return body(HttpStatus.METHOD_NOT_ALLOWED, "That endpoint does not accept " + ex.getMethod(), null);
    }

    /** Malformed or missing JSON body. A client bug, not a server one. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> unreadableBody(HttpMessageNotReadableException ex) {
        return body(HttpStatus.BAD_REQUEST, "Request body is missing or malformed", null);
    }

    /**
     * A denial from {@code @PreAuthorize}. Method security throws this inside
     * the controller, so it never reaches the {@code accessDeniedHandler} in
     * SecurityConfig — without this method the catch-all below would turn every
     * "you may not do that" into a 500 and log a stack trace for it. The two
     * have to stay in step: same status, same wording.
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiErrorResponse> accessDenied(AccessDeniedException ex) {
        return body(HttpStatus.FORBIDDEN, "You do not have access to this", null);
    }

    /**
     * The catch-all. The real message and stack go to the log with the request
     * id; the caller gets a generic line, because an exception message can
     * carry a table name, a SQL fragment or another tenant's identifier.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> unexpected(Exception ex) {
        // A short reference the screen shows and the log line carries, so
        // "it said something went wrong" can be matched to one stack trace
        // on a server nobody else can read. Eight hex characters: random,
        // not derived from anything the caller sent.
        String ref = Long.toHexString(java.util.concurrent.ThreadLocalRandom.current().nextLong() | (1L << 62))
                .substring(0, 8).toUpperCase(java.util.Locale.ROOT);
        log.error("Unhandled exception [ref {}]", ref, ex);
        return body(HttpStatus.INTERNAL_SERVER_ERROR,
                "Something went wrong. Please try again, and quote ref " + ref + " if it keeps happening.", null);
    }

    private ResponseEntity<ApiErrorResponse> body(HttpStatus status, String message, String field) {
        return ResponseEntity.status(status).body(new ApiErrorResponse(message, status.value(), field));
    }

    private ResponseEntity<ApiErrorResponse> body(HttpStatus status, String message, String field,
                                                  java.util.Map<String, Object> details) {
        return ResponseEntity.status(status).body(new ApiErrorResponse(message, status.value(), field, details));
    }
}
