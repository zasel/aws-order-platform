package com.example.orders;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Base64;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.secretsmanager.SecretsManagerClient;

/** Separate, Cognito-protected attachment capability; never writes Orders or publishes events. */
public final class AttachmentHandler implements RequestHandler<APIGatewayV2HTTPEvent, APIGatewayV2HTTPResponse> {
    private final OrderRepository repository;
    private final AttachmentStorage storage;
    private final AttachmentTokens tokens;
    public AttachmentHandler() {
        this(new DynamoDbOrderRepository(), new S3AttachmentStorage(S3Presigner.create(), S3Client.builder()
            .overrideConfiguration(c -> c.apiCallTimeout(java.time.Duration.ofSeconds(4)).apiCallAttemptTimeout(java.time.Duration.ofSeconds(2))).build(),
            System.getenv("ATTACHMENTS_BUCKET"), System.getenv("ATTACHMENTS_KEY_ARN")),
            new AttachmentTokens(new AttachmentSecret(SecretsManagerClient.builder()
                .overrideConfiguration(c -> c.apiCallTimeout(java.time.Duration.ofSeconds(4)).apiCallAttemptTimeout(java.time.Duration.ofSeconds(2))).build(), System.getenv("ATTACHMENT_SECRET_ARN"), Clock.systemUTC()), Clock.systemUTC()));
    }
    public AttachmentHandler(OrderRepository repository, AttachmentStorage storage, AttachmentTokens tokens) {
        this.repository = repository; this.storage = storage; this.tokens = tokens;
    }
    @Override public APIGatewayV2HTTPResponse handleRequest(APIGatewayV2HTTPEvent event, Context context) {
        String order = null;
        try {
            var jwt = event == null || event.getRequestContext() == null || event.getRequestContext().getAuthorizer() == null
                ? null : event.getRequestContext().getAuthorizer().getJwt();
            String subject = jwt == null || jwt.getClaims() == null ? null : jwt.getClaims().get("sub");
            if (subject == null) return response(401, Map.of("message", "Authentication required"));
            canonicalUuid(subject);
            order = event.getPathParameters() == null ? null : event.getPathParameters().get("orderId"); canonicalUuid(order);
            String route = event.getRouteKey();
            boolean upload = "POST /orders/{orderId}/attachments/upload-url".equals(route);
            if (!upload && !"POST /orders/{orderId}/attachments/download-url".equals(route)) return response(404, Map.of("message", "Route not found"));
            if (event.getBody() == null || event.getBody().length() > 8192) throw new IllegalArgumentException();
            String body = Boolean.TRUE.equals(event.getIsBase64Encoded())
                ? new String(Base64.getDecoder().decode(event.getBody()), StandardCharsets.UTF_8) : event.getBody();
            var input = Http.JSON.readTree(body);
            if (input == null || !input.isObject()) throw new IllegalArgumentException();
            String id, reference = null, type = null, checksum = null; long size = 0;
            if (upload) {
                type = input.path("contentType").asText(); checksum = input.path("checksumSHA256").asText();
                var length = input.path("sizeBytes");
                if (!Set.of("application/pdf", "text/plain", "image/png", "image/jpeg").contains(type)
                    || !length.isIntegralNumber() || !length.canConvertToLong() || length.longValue() <= 0 || length.longValue() > 5242880
                    || !checksum.matches("[A-Za-z0-9+/]{43}=" ) || Base64.getDecoder().decode(checksum).length != 32) throw new IllegalArgumentException();
                size = length.longValue(); id = UUID.randomUUID().toString();
            } else {
                if (!input.path("attachmentToken").isTextual()) throw new IllegalArgumentException();
                id = tokens.verify(input.path("attachmentToken").textValue(), order, subject);
            }
            if (repository.find(order).isEmpty()) return response(404, Map.of("message", "Order not found"));
            String key = "orders/" + order + "/users/" + subject + "/" + id;
            AttachmentStorage.Link link;
            if (upload) { reference = tokens.issue(order, subject, id); link = storage.upload(key, type, size, checksum); }
            else link = storage.download(key);
            Http.log(context, upload ? "attachmentUploadUrl" : "attachmentDownloadUrl", 200, order, null);
            return response(200, reference == null ? Map.of("link", link) : Map.of("link", link, "attachmentToken", reference, "referenceExpiresInSeconds", 86400));
        } catch (IllegalArgumentException | com.fasterxml.jackson.core.JsonProcessingException e) {
            Http.log(context, "attachmentUrl", 400, order, null); return response(400, Map.of("message", "Invalid attachment request or reference"));
        } catch (S3Exception e) {
            if (e.statusCode() == 404 || e.statusCode() == 403) {
                Http.log(context, "attachmentUnavailable", 404, order, e);
                return response(404, Map.of("message", "Attachment not found or inaccessible"));
            }
            Http.log(context, "attachmentUrl", 500, order, e); return response(500, Map.of("message", "Attachment service unavailable"));
        } catch (Exception e) {
            Http.log(context, "attachmentUrl", 500, order, e); return response(500, Map.of("message", "Attachment service unavailable"));
        }
    }
    private static void canonicalUuid(String value) {
        if (value == null || !UUID.fromString(value).toString().equals(value)) throw new IllegalArgumentException();
    }
    private static APIGatewayV2HTTPResponse response(int status, Object body) {
        var response = Http.response(status, body); response.getHeaders().put("Cache-Control", "no-store"); return response;
    }
}
