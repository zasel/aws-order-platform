package com.example.orders;

import java.time.Duration;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.ServerSideEncryption;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

public final class S3AttachmentStorage implements AttachmentStorage {
    private final S3Presigner signer;
    private final S3Client s3;
    private final String bucket, kmsArn;
    public S3AttachmentStorage(S3Presigner signer, S3Client s3, String bucket, String kmsArn) {
        this.signer = signer; this.s3 = s3; this.bucket = bucket; this.kmsArn = kmsArn;
    }
    @Override public Link upload(String key, String type, long size, String checksum) {
        var request = PutObjectRequest.builder().bucket(bucket).key(key).contentType(type).contentLength(size)
            .checksumSHA256(checksum).serverSideEncryption(ServerSideEncryption.AWS_KMS).ssekmsKeyId(kmsArn)
            .ifNoneMatch("*").build();
        var signed = signer.presignPutObject(r -> r.signatureDuration(Duration.ofMinutes(5)).putObjectRequest(request));
        return new Link(signed.url().toString(), "PUT", signed.signedHeaders(), 300);
    }
    @Override public Link download(String key) {
        // HeadObject requires GetObject. Without ListBucket S3 can return 403 for missing keys.
        s3.headObject(r -> r.bucket(bucket).key(key));
        var request = GetObjectRequest.builder().bucket(bucket).key(key)
            .responseContentDisposition("attachment; filename=\"order-attachment\"")
            .responseContentType("application/octet-stream").build();
        var signed = signer.presignGetObject(r -> r.signatureDuration(Duration.ofMinutes(5)).getObjectRequest(request));
        return new Link(signed.url().toString(), "GET", signed.signedHeaders(), 300);
    }
}
