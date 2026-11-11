package com.example.orders;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.LambdaLogger;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.secretsmanager.SecretsManagerClient;
import software.amazon.awssdk.services.secretsmanager.model.GetSecretValueResponse;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AttachmentTests {
    static final String ORDER = "11111111-1111-4111-8111-111111111111", SUBJECT = "22222222-2222-4222-8222-222222222222";
    static final String OBJECT = "33333333-3333-4333-8333-333333333333";
    static final byte[] TEST_KEY = "test-only-not-a-deployed-secret-01234567890123456789".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    static final Clock NOW = Clock.fixed(Instant.parse("2026-11-11T12:00:00Z"), ZoneOffset.UTC);
    static final String CHECKSUM = Base64.getEncoder().encodeToString(new byte[32]);
    final AttachmentTokens tokens = new AttachmentTokens(() -> TEST_KEY, NOW);
    OrderRepository repository; AttachmentStorage storage; Context context; LambdaLogger logger;
    @BeforeEach void setup() {
        repository = mock(OrderRepository.class); storage = mock(AttachmentStorage.class); context = mock(Context.class); logger = mock(LambdaLogger.class);
        when(context.getLogger()).thenReturn(logger); when(context.getAwsRequestId()).thenReturn("test-request");
        when(repository.find(ORDER)).thenReturn(Optional.of(new Order(ORDER, "sample-customer", "sample-product", 1, BigDecimal.ONE, "PROCESSED")));
        var link = new AttachmentStorage.Link("https://example.invalid/sensitive-presigned-url", "PUT", Map.of(), 300);
        when(storage.upload(anyString(), anyString(), anyLong(), anyString())).thenReturn(link);
        when(storage.download(anyString())).thenReturn(link);
    }
    APIGatewayV2HTTPEvent event(boolean upload, String body) {
        var e = mock(APIGatewayV2HTTPEvent.class, RETURNS_DEEP_STUBS);
        when(e.getRequestContext().getAuthorizer().getJwt().getClaims()).thenReturn(Map.of("sub", SUBJECT));
        when(e.getPathParameters()).thenReturn(Map.of("orderId", ORDER));
        when(e.getRouteKey()).thenReturn("POST /orders/{orderId}/attachments/" + (upload ? "upload-url" : "download-url"));
        when(e.getBody()).thenReturn(body); return e;
    }
    String validBody() { return "{\"contentType\":\"text/plain\",\"sizeBytes\":5,\"checksumSHA256\":\"" + CHECKSUM + "\"}"; }
    @Test void uploadBindsKeyAndReferenceToCallerAndDoesNotWriteOrderOrLogCapabilities() throws Exception {
        var response = new AttachmentHandler(repository, storage, tokens).handleRequest(event(true, validBody()), context);
        assertEquals(200, response.getStatusCode()); assertEquals("no-store", response.getHeaders().get("Cache-Control"));
        var reference = Http.JSON.readTree(response.getBody()).path("attachmentToken").asText();
        var id = tokens.verify(reference, ORDER, SUBJECT);
        verify(storage).upload("orders/" + ORDER + "/users/" + SUBJECT + "/" + id, "text/plain", 5L, CHECKSUM);
        verify(repository, never()).save(any());
        verify(logger).log(argThat((String text) -> text.contains("attachmentUploadUrl") && !text.contains(reference) && !text.contains("presigned-url") && !text.contains(SUBJECT)));
    }
    @Test void downloadAcceptsOnlyValidCallerReference() throws Exception {
        var token = tokens.issue(ORDER, SUBJECT, OBJECT);
        var response = new AttachmentHandler(repository, storage, tokens).handleRequest(event(false, Http.JSON.writeValueAsString(Map.of("attachmentToken", token))), context);
        assertEquals(200, response.getStatusCode()); verify(storage).download("orders/" + ORDER + "/users/" + SUBJECT + "/" + OBJECT);
    }
    @ParameterizedTest @ValueSource(strings = {"{}", "null", "[]", "{} {}", "{", "{\"sizeBytes\":5242881}", "{\"contentType\":\"text/html\",\"sizeBytes\":1}"})
    void invalidRequestsNeverSign(String body) {
        assertEquals(400, new AttachmentHandler(repository, storage, tokens).handleRequest(event(true, body), context).getStatusCode());
        verifyNoInteractions(storage, repository);
    }
    @Test void rejectsMissingAuthenticationAndPathTraversal() {
        assertEquals(401, new AttachmentHandler(repository, storage, tokens).handleRequest(null, context).getStatusCode());
        var e = event(true, validBody()); when(e.getPathParameters()).thenReturn(Map.of("orderId", "../other"));
        assertEquals(400, new AttachmentHandler(repository, storage, tokens).handleRequest(e, context).getStatusCode()); verifyNoInteractions(storage, repository);
    }
    @Test void rejectsBadSizeAndChecksumEvenWithOtherwiseValidFields() {
        for (String body : List.of(validBody().replace("\"sizeBytes\":5", "\"sizeBytes\":0"), validBody().replace("\"sizeBytes\":5", "\"sizeBytes\":5242881"), validBody().replace(CHECKSUM, "bad-checksum")))
            assertEquals(400, new AttachmentHandler(repository, storage, tokens).handleRequest(event(true, body), context).getStatusCode());
        verifyNoInteractions(storage, repository);
    }
    @Test void missingOrderAndServiceFailureDoNotLeakDetails() {
        when(repository.find(ORDER)).thenReturn(Optional.empty());
        assertEquals(404, new AttachmentHandler(repository, storage, tokens).handleRequest(event(true, validBody()), context).getStatusCode());
        when(repository.find(ORDER)).thenThrow(new IllegalStateException("secret-and-url-upstream"));
        var response = new AttachmentHandler(repository, storage, tokens).handleRequest(event(true, validBody()), context);
        assertEquals(500, response.getStatusCode()); assertFalse(response.getBody().contains("secret-and-url"));
    }
    @Test void secretFailureReturnsServerErrorAndMissingObjectReturns404() throws Exception {
        var unavailable = new AttachmentTokens(() -> { throw new IllegalStateException("private upstream response"); }, NOW);
        var body = Http.JSON.writeValueAsString(Map.of("attachmentToken", tokens.issue(ORDER, SUBJECT, OBJECT)));
        assertEquals(500, new AttachmentHandler(repository, storage, unavailable).handleRequest(event(false, body), context).getStatusCode());
        when(storage.download(anyString())).thenThrow(S3Exception.builder().statusCode(404).build());
        assertEquals(404, new AttachmentHandler(repository, storage, tokens).handleRequest(event(false, body), context).getStatusCode());
    }
    @Test void referencesRejectTamperingWrongOrderWrongCallerAndExpiry() {
        String token = tokens.issue(ORDER, SUBJECT, OBJECT);
        assertEquals(OBJECT, tokens.verify(token, ORDER, SUBJECT));
        assertThrows(IllegalArgumentException.class, () -> tokens.verify(token + "a", ORDER, SUBJECT));
        assertThrows(IllegalArgumentException.class, () -> tokens.verify(token, OBJECT, SUBJECT));
        assertThrows(IllegalArgumentException.class, () -> tokens.verify(token, ORDER, OBJECT));
        assertThrows(IllegalArgumentException.class, () -> new AttachmentTokens(() -> TEST_KEY, Clock.offset(NOW, java.time.Duration.ofDays(1))).verify(token, ORDER, SUBJECT));
        assertThrows(IllegalArgumentException.class, () -> tokens.verify("invalid", ORDER, SUBJECT));
    }
    @Test void signingKeyIsCachedDefensivelyAndRefreshesAfterFiveMinutes() {
        var client = mock(SecretsManagerClient.class); var clock = mock(Clock.class);
        when(clock.millis()).thenReturn(0L);
        when(client.getSecretValue(any(java.util.function.Consumer.class))).thenReturn(GetSecretValueResponse.builder().secretString(new String(TEST_KEY, java.nio.charset.StandardCharsets.UTF_8)).build());
        var provider = new AttachmentSecret(client, "test-secret-arn", clock);
        var first = provider.get(); first[0] = 0; assertNotEquals(0, provider.get()[0]);
        verify(client, times(1)).getSecretValue(any(java.util.function.Consumer.class));
        when(clock.millis()).thenReturn(300000L); provider.get();
        verify(client, times(2)).getSecretValue(any(java.util.function.Consumer.class));
    }
    @Test void secretServiceErrorsAndShortKeysFailClosedWithoutExposingDetails() {
        var client = mock(SecretsManagerClient.class);
        when(client.getSecretValue(any(java.util.function.Consumer.class))).thenThrow(new IllegalStateException("private secret response"));
        var error = assertThrows(IllegalStateException.class, () -> new AttachmentSecret(client, "test-arn", NOW).get());
        assertFalse(error.getMessage().contains("private"));
        when(client.getSecretValue(any(java.util.function.Consumer.class))).thenReturn(GetSecretValueResponse.builder().secretString("short").build());
        assertThrows(IllegalStateException.class, () -> new AttachmentSecret(client, "test-arn", NOW).get());
    }
    @Test void presignerIncludesEncryptionChecksumConditionalWriteAndLengthWithoutNetwork() {
        try (var signer = S3Presigner.builder().region(Region.US_EAST_1).credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test-key", "test-secret"))).build()) {
            var storage = new S3AttachmentStorage(signer, mock(S3Client.class), "test-attachments", "arn:aws:kms:us-east-1:123456789012:key/test-only");
            var link = storage.upload("orders/test/users/test/id", "text/plain", 5, CHECKSUM);
            assertEquals(300, link.expiresInSeconds()); assertEquals("PUT", link.method());
            assertEquals(List.of("*"), link.headers().get("if-none-match"));
            assertEquals(List.of("5"), link.headers().get("content-length"));
            assertEquals(List.of("aws:kms"), link.headers().get("x-amz-server-side-encryption"));
            assertEquals(List.of(CHECKSUM), link.headers().get("x-amz-checksum-sha256"));
            var get = storage.download("orders/test/users/test/id");
            assertEquals("GET", get.method()); assertTrue(get.url().contains("response-content-disposition="));
        }
    }
}
