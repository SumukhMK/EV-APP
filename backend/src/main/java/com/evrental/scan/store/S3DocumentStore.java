package com.evrental.scan.store;

import java.net.URL;
import java.time.Duration;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.ServerSideEncryption;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/**
 * An S3-compatible bucket (AWS S3, MinIO, R2). The bucket must be private;
 * this class never sets an ACL, so objects inherit the bucket's.
 *
 * <p>Closed by Spring at shutdown, which releases the HTTP client.
 */
public class S3DocumentStore implements DocumentStore, AutoCloseable {

    static final String CONTENT_TYPE = "image/jpeg";

    private final S3Client s3;
    private final S3Presigner presigner;
    private final String bucket;

    public S3DocumentStore(S3Client s3, S3Presigner presigner, String bucket) {
        this.s3 = s3;
        this.presigner = presigner;
        this.bucket = bucket;
    }

    @Override
    public boolean enabled() {
        return true;
    }

    @Override
    public void put(String key, byte[] jpeg) {
        s3.putObject(b -> b.bucket(bucket).key(key)
                        .contentType(CONTENT_TYPE)
                        .serverSideEncryption(ServerSideEncryption.AES256),
                RequestBody.fromBytes(jpeg));
    }

    /** Signed locally; no request reaches the store until the link is opened. */
    @Override
    public URL presignedGet(String key, Duration ttl) {
        return presigner.presignGetObject(p -> p.signatureDuration(ttl)
                        .getObjectRequest(g -> g.bucket(bucket).key(key)))
                .url();
    }

    @Override
    public void delete(String key) {
        s3.deleteObject(b -> b.bucket(bucket).key(key));
    }

    @Override
    public void close() {
        presigner.close();
        s3.close();
    }
}
