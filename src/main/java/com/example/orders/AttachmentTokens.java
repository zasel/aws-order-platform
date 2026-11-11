package com.example.orders;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Signed references are bound to an order, Cognito subject and 24-hour lifetime. */
public final class AttachmentTokens {
    private final Supplier<byte[]> secret;
    private final Clock clock;
    public AttachmentTokens(Supplier<byte[]> secret, Clock clock) { this.secret = secret; this.clock = clock; }
    public String issue(String order, String subject, String id) {
        try {
            String payload = Base64.getUrlEncoder().withoutPadding().encodeToString(Http.JSON.writeValueAsBytes(
                Map.of("v", 1, "order", order, "subject", subject, "id", id, "exp", clock.instant().getEpochSecond() + 86400)));
            return payload + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(sign(payload));
        } catch (Exception e) { throw new IllegalStateException("Cannot issue attachment reference"); }
    }
    public String verify(String token, String order, String subject) {
        if (token == null || token.length() > 2048) throw new IllegalArgumentException("Invalid attachment reference");
        String[] parts = token.split("\\.", -1);
        if (parts.length != 2) throw new IllegalArgumentException("Invalid attachment reference");
        byte[] signature;
        try { signature = Base64.getUrlDecoder().decode(parts[1]); }
        catch (IllegalArgumentException e) { throw new IllegalArgumentException("Invalid attachment reference"); }
        // Secret service failures must propagate as server errors, not masquerade as bad user input.
        if (!MessageDigest.isEqual(sign(parts[0]), signature)) throw new IllegalArgumentException("Invalid attachment reference");
        try {
            var claims = Http.JSON.readTree(Base64.getUrlDecoder().decode(parts[0]));
            String id = claims.path("id").asText();
            if (claims.path("v").asInt() != 1 || !order.equals(claims.path("order").asText())
                || !subject.equals(claims.path("subject").asText()) || !claims.path("exp").isIntegralNumber()
                || claims.path("exp").asLong() <= clock.instant().getEpochSecond()
                || !UUID.fromString(id).toString().equals(id)) throw new IllegalArgumentException();
            return id;
        } catch (Exception e) { throw new IllegalArgumentException("Invalid attachment reference"); }
    }
    private byte[] sign(String value) {
        byte[] key = secret.get();
        if (key == null || key.length < 32) throw new IllegalStateException("Attachment signing key unavailable");
        try {
            var mac = Mac.getInstance("HmacSHA256"); mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) { throw new IllegalStateException("Attachment signing failed"); }
    }
}
