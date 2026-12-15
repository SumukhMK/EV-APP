package com.evrental.scan;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The scan module's beans that are not plain components. */
@Configuration
@EnableConfigurationProperties(ScanProperties.class)
public class ScanConfig {

    /**
     * UIDAI's signing certificates, read once at boot. A bad certificate file
     * stops the app here rather than leaving every real card unverified.
     */
    @Bean
    public SecureQrVerifier secureQrVerifier() {
        return SecureQrVerifier.fromClasspath();
    }
}
