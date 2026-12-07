/**
 * Reading identity and vehicle numbers off photographs.
 *
 * <p>This package holds the pure rules about the numbers themselves — what
 * makes an Aadhaar or a chassis number plausible — with no I/O, so the
 * onboarding validation and the scan endpoints judge a number the same way.
 *
 * <p>It also decodes the QR printed on Aadhaar cards ({@link
 * com.evrental.scan.AadhaarQrDecoder}) and checks UIDAI's signature on it; the
 * only I/O there is reading UIDAI's certificates off the classpath.
 */
package com.evrental.scan;
