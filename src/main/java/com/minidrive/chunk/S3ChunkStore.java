package com.minidrive.chunk;

import java.net.URI;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

/** Saves chunks in Neon's file storage, which understands the S3 language. Used online. */
@Component
@ConditionalOnProperty(name = "storage.type", havingValue = "s3")
public class S3ChunkStore implements ChunkStore {

    private final S3Client s3;
    private final String bucket;

    public S3ChunkStore(@Value("${storage.s3.endpoint}") URI endpoint,
                        @Value("${storage.s3.region}") String region,
                        @Value("${storage.s3.bucket}") String bucket,
                        @Value("${storage.s3.key-id}") String keyId,
                        @Value("${storage.s3.secret}") String secret) {
        this.bucket = bucket;
        this.s3 = S3Client.builder()
                .endpointOverride(endpoint)
                .region(Region.of(region))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(keyId, secret)))
                .httpClient(UrlConnectionHttpClient.create())
                // Neon supports only addresses like endpoint/bucket/key.
                .forcePathStyle(true)
                // Send the plain bytes. By default the library wraps them in extra signature text.
                .serviceConfiguration(settings -> settings.chunkedEncodingEnabled(false))
                .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                .build();
    }

    @Override
    public void put(String key, byte[] bytes) {
        s3.putObject(request -> request.bucket(bucket).key(key), RequestBody.fromBytes(bytes));
    }

    @Override
    public byte[] get(String key) {
        return s3.getObjectAsBytes(request -> request.bucket(bucket).key(key)).asByteArray();
    }

    @Override
    public void delete(String key) {
        s3.deleteObject(request -> request.bucket(bucket).key(key));
    }
}
