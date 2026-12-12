package com.evrental.scan;

/** Where a value came from, so the UI can say how far to trust it. */
public enum ScanSource { SECURE_QR, OLD_QR, PDF_TEXT, OCR, DEVICE_QR, DEVICE_OCR, NONE }
