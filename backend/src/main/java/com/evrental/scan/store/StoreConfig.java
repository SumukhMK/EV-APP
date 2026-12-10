package com.evrental.scan.store;

import com.evrental.scan.ScanProperties;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/**
 * Picks the document store from {@code app.scan.storage-enabled}. Off gives
 * {@link DisabledDocumentStore}; on needs the bucket settings, and a missing
 * one stops the app at boot rather than failing on the first kept copy.
 */
@Configuration
@EnableConfigurationProperties(StoreConfig.StorageProperties.class)
public class StoreConfig {

    /**
     * Where copies go, from {@code SCAN_STORAGE_*}.
     *
     * @param endpoint blank for AWS S3; the store's URL for MinIO, R2 and the like
     */
    @ConfigurationProperties("app.scan.storage")
    public record StorageProperties(String endpoint, String region, String bucket,
                                    String accessKey, String secretKey) {
    }

    @Bean
    public DocumentStore documentStore(ScanProperties scan, StorageProperties storage) {
        if (!scan.storageEnabled()) {
            return new DisabledDocumentStore();
        }
        requireSettings(storage);
        StaticCredentialsProvider credentials = StaticCredentialsProvider.create(
                AwsBasicCredentials.create(storage.accessKey(), storage.secretKey()));
        Region region = Region.of(storage.region().trim());
        // Anything but AWS itself is addressed by path (host/bucket/key):
        // MinIO has no per-bucket DNS names.
        boolean custom = !isBlank(storage.endpoint());
        S3ClientBuilder client = S3Client.builder()
                .httpClient(UrlConnectionHttpClient.create())
                .credentialsProvider(credentials)
                .region(region)
                .forcePathStyle(custom)
                // Default checksums add headers some S3-compatible stores reject.
                .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED);
        S3Presigner.Builder presigner = S3Presigner.builder()
                .credentialsProvider(credentials)
                .region(region)
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(custom).build());
        if (custom) {
            URI endpoint = URI.create(storage.endpoint().trim());
            client.endpointOverride(endpoint);
            presigner.endpointOverride(endpoint);
        }
        return new S3DocumentStore(client.build(), presigner.build(), storage.bucket().trim());
    }

    /** Names the missing settings, never their values. */
    private static void requireSettings(StorageProperties s) {
        List<String> missing = new ArrayList<>();
        if (isBlank(s.region())) {
            missing.add("SCAN_STORAGE_REGION");
        }
        if (isBlank(s.bucket())) {
            missing.add("SCAN_STORAGE_BUCKET");
        }
        if (isBlank(s.accessKey())) {
            missing.add("SCAN_STORAGE_ACCESS_KEY");
        }
        if (isBlank(s.secretKey())) {
            missing.add("SCAN_STORAGE_SECRET_KEY");
        }
        if (!missing.isEmpty()) {
            throw new IllegalStateException("SCAN_STORAGE_ENABLED is true but these are not set: " + missing);
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
