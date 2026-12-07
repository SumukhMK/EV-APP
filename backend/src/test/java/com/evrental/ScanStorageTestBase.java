package com.evrental;

import java.net.URI;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MinIOContainer;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.S3Object;

/**
 * Scan tests with copies switched on, against a real S3-compatible store.
 *
 * <p>One MinIO for every subclass, and the same configuration as the other
 * scan tests plus the storage settings, so all storage tests share one Spring
 * context. MinIO is given a static KMS key because the store asks for
 * server-side encryption on every put, which MinIO refuses without one.
 *
 * <p>The image is the community build of MinIO: the upstream {@code
 * minio/minio} images are no longer published.
 */
@ContextConfiguration(classes = ScanAadhaarApiTest.FixtureKey.class)
abstract class ScanStorageTestBase extends ScanTestBase {

    static final String BUCKET = "scan-copies";

    @SuppressWarnings("resource")
    static final MinIOContainer MINIO = new MinIOContainer(
            DockerImageName.parse("pgsty/minio:RELEASE.2026-08-04T00-00-00Z").asCompatibleSubstituteFor("minio/minio"))
            .withEnv("MINIO_KMS_SECRET_KEY", "scan-test-key:" + Base64.getEncoder().encodeToString(new byte[32]));

    static final S3Client S3;

    static {
        MINIO.start();
        Runtime.getRuntime().addShutdownHook(new Thread(MINIO::stop));
        S3 = S3Client.builder()
                .httpClient(UrlConnectionHttpClient.create())
                .endpointOverride(URI.create(MINIO.getS3URL()))
                .region(Region.US_EAST_1)
                .forcePathStyle(true)
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(MINIO.getUserName(), MINIO.getPassword())))
                .build();
        S3.createBucket(b -> b.bucket(BUCKET));
    }

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry registry) {
        registry.add("app.scan.storage-enabled", () -> "true");
        registry.add("app.scan.storage.endpoint", MINIO::getS3URL);
        registry.add("app.scan.storage.region", () -> "us-east-1");
        registry.add("app.scan.storage.bucket", () -> BUCKET);
        registry.add("app.scan.storage.access-key", MINIO::getUserName);
        registry.add("app.scan.storage.secret-key", MINIO::getPassword);
    }

    @BeforeEach
    @AfterEach
    void emptyBucketAndStubs() {
        for (S3Object o : S3.listObjectsV2(b -> b.bucket(BUCKET)).contents()) {
            S3.deleteObject(b -> b.bucket(BUCKET).key(o.key()));
        }
        ScanAadhaarApiTest.OCR.set(null);
        ScanAadhaarApiTest.OCR_MODES.clear();
    }

    static List<String> keys() {
        return S3.listObjectsV2(b -> b.bucket(BUCKET)).contents().stream().map(S3Object::key).toList();
    }

    static void putObject(String key, byte[] bytes) {
        S3.putObject(b -> b.bucket(BUCKET).key(key).contentType("image/jpeg"), RequestBody.fromBytes(bytes));
    }

    static byte[] getObject(String key) {
        return S3.getObjectAsBytes(b -> b.bucket(BUCKET).key(key)).asByteArray();
    }

    static boolean exists(String key) {
        try {
            S3.headObject(b -> b.bucket(BUCKET).key(key));
            return true;
        } catch (NoSuchKeyException e) {
            return false;
        } catch (software.amazon.awssdk.services.s3.model.S3Exception e) {
            if (e.statusCode() == 404) {
                return false;
            }
            throw e;
        }
    }
}
