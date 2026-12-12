# UIDAI certificates for Secure QR signatures

`SecureQrVerifier.fromClasspath()` loads every `*.cer` file in this folder
(PEM or DER X.509) and treats a Secure QR as `VERIFIED` when any one of the
keys accepts its SHA256withRSA signature. With no files here the app still
runs; every Secure QR then reads as `NOT_VERIFIED`.

## Where these come from

UIDAI publishes them on its "Data and Downloads" page,
<https://uidai.gov.in/en/data-and-download>, under **Offline e-KYC public key
certificates** ("for validating the digital signature of Aadhaar Paperless
Offline e-KYC and Secure QR Code"). The files below were downloaded from
`https://backend.uidai.gov.in/get/files/media/document/2026-07/<file>` in
December 2026. Each is a UIDAI document-signer certificate (RSA 2048) issued by
a licensed Indian CA.

| File | Table on the page | Subject CN | Valid until | SHA-256 of the file |
|---|---|---|---|---|
| `uidai_offline_publickey_2026.cer` | Paperless Offline e-KYC | DS Unique Identification Authority of India 06 | 2029-02-03 | `1ea1c3468af581964056203264d470c14b890f928aea72eff611637d88f36a26` |
| `uidai_offline_publickey_17022026.cer` | Paperless Offline e-KYC | DS Unique Identification Authority of India 05 | 2026-02-16 | `68607e079d81ecbf7368b07b1ab5317f1f006934016feef9393cbbb7b9dd49f7` |
| `uidai_offline_publickey_26022021.cer` | Paperless Offline e-KYC | DS UNIQUE IDENTIFICATION AUTHORITY OF INDIA 05 | 2024-02-27 | `288475ef50ac1e73550f487062ef6a8a9580310dd1e312d069faaa1331e4847f` |
| `uidai_12_06_18_cer.cer` | Secure QR Code | DS UNIQUE IDENTIFICATION AUTHORITY OF INDIA 7 | 2021-06-07 | `3e6a1503f302a7c33b182dd20e0a6853eef77bbb24acc98c91cf16f678d8a977` |

Expired certificates are kept on purpose: the verifier does not check expiry,
because a card printed while a certificate was valid is still genuine after
it lapses. Extra genuine UIDAI keys cannot cause a false `VERIFIED` — that
would need UIDAI's private key — they only let more real cards verify.

The page also lists `uidai_prod_cdup.cer` under Secure QR Code (expired
2020-06-07); its download timed out and it is not included yet.

## Adding a rotated certificate

1. Download the new `.cer` from the page above, over HTTPS, from uidai.gov.in
   only. Never take one from a third-party repo or blog.
2. Check it: `openssl x509 -in <file> -noout -subject -issuer -dates`
   (add `-inform DER` if it is binary). The subject must be UIDAI and the
   issuer a licensed Indian CA.
3. Drop it in this folder under UIDAI's own file name, add a row to the table,
   and redeploy. Keep the older files.

A file here that is not a certificate makes `fromClasspath()` throw an
`IllegalStateException` naming the file, rather than being skipped silently.

Tests never depend on these files: the fixtures sign with a freshly generated
key that none of these certificates match.
