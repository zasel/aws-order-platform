package com.example.orders;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.function.Supplier;
import software.amazon.awssdk.services.secretsmanager.SecretsManagerClient;

/** Five-minute per-environment cache; never logs the secret or upstream response. */
public final class AttachmentSecret implements Supplier<byte[]> {
    private final SecretsManagerClient client;
    private final String arn;
    private final Clock clock;
    private byte[] cached;
    private long expires;
    public AttachmentSecret(SecretsManagerClient client, String arn, Clock clock) { this.client = client; this.arn = arn; this.clock = clock; }
    @Override public synchronized byte[] get() {
        if (cached == null || clock.millis() >= expires) {
            try {
                String value = client.getSecretValue(r -> r.secretId(arn).versionStage("AWSCURRENT")).secretString();
                if (value == null || value.length() < 32) throw new IllegalStateException();
                cached = value.getBytes(StandardCharsets.UTF_8); expires = clock.millis() + 300000;
            } catch (Exception e) { throw new IllegalStateException("Attachment signing key unavailable"); }
        }
        return cached.clone();
    }
}
