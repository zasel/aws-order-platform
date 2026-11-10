package com.example.orders;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.signer.Aws4Signer;
import software.amazon.awssdk.auth.signer.params.Aws4SignerParams;
import software.amazon.awssdk.http.SdkHttpFullRequest;
import software.amazon.awssdk.http.SdkHttpMethod;
import software.amazon.awssdk.regions.Region;

/** Signs the AppSync data-plane request using the Lambda execution role, never a user token. */
public final class IamAppSyncPublisher implements OrderUpdatePublisher {
    static final String MUTATION = """
        mutation PublishOrderUpdate($input: OrderUpdateInput!) {
          publishOrderUpdate(input: $input) {
            orderId customerId productId quantity price status eventId updatedAt
          }
        }
        """;
    public record Response(int status, String body) {}
    @FunctionalInterface public interface Transport { Response send(HttpRequest request) throws Exception; }
    private final URI endpoint;
    private final Region region;
    private final AwsCredentialsProvider credentials;
    private final Transport transport;

    public IamAppSyncPublisher() {
        this(URI.create(System.getenv("APPSYNC_GRAPHQL_URL")), Region.of(System.getenv("AWS_REGION")),
            DefaultCredentialsProvider.create(), defaultTransport());
    }

    public IamAppSyncPublisher(URI endpoint, Region region, AwsCredentialsProvider credentials, Transport transport) {
        if (!"https".equals(endpoint.getScheme()) || endpoint.getHost() == null
            || !endpoint.getHost().endsWith(".appsync-api." + region.id() + ".amazonaws.com")
            || !"/graphql".equals(endpoint.getPath()) || endpoint.getRawQuery() != null
            || endpoint.getFragment() != null || endpoint.getUserInfo() != null
            || (endpoint.getPort() != -1 && endpoint.getPort() != 443))
            throw new IllegalArgumentException("Expected a regional HTTPS AppSync endpoint");
        this.endpoint = endpoint; this.region = region; this.credentials = credentials; this.transport = transport;
    }

    private static Transport defaultTransport() {
        var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
            .followRedirects(HttpClient.Redirect.NEVER).build();
        return request -> {
            var response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new Response(response.statusCode(), response.body());
        };
    }

    @Override public void publish(Order order, String eventId, String updatedAt) throws Exception {
        var input = Map.of("orderId", order.orderId(), "customerId", order.customerId(), "productId", order.productId(),
            "quantity", order.quantity(), "price", order.price().toPlainString(), "status", order.status(),
            "eventId", eventId, "updatedAt", updatedAt);
        byte[] body = Http.JSON.writeValueAsBytes(Map.of("query", MUTATION, "variables", Map.of("input", input)));
        var unsigned = SdkHttpFullRequest.builder().uri(endpoint).method(SdkHttpMethod.POST)
            .putHeader("Content-Type", "application/json").putHeader("Accept", "application/json")
            .contentStreamProvider(() -> new ByteArrayInputStream(body)).build();
        var signed = Aws4Signer.create().sign(unsigned, Aws4SignerParams.builder()
            .signingName("appsync").signingRegion(region).awsCredentials(credentials.resolveCredentials()).build());
        var request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(5))
            .POST(HttpRequest.BodyPublishers.ofByteArray(body));
        signed.headers().forEach((name, values) -> {
            // java.net.http supplies Host/Content-Length itself; signed Host still matches the endpoint.
            if (!name.equalsIgnoreCase("host") && !name.equalsIgnoreCase("content-length"))
                values.forEach(value -> request.header(name, value));
        });
        Response response;
        try { response = transport.send(request.build()); }
        catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); throw new IllegalStateException("AppSync request interrupted"); }
        if (response.status() != 200) throw new IllegalStateException("AppSync HTTP request failed");
        var json = Http.JSON.readTree(response.body());
        if (json == null || (json.hasNonNull("errors") && (!json.get("errors").isArray() || !json.get("errors").isEmpty())))
            throw new IllegalStateException("AppSync GraphQL request failed");
        var result = json.path("data").path("publishOrderUpdate");
        if (!order.orderId().equals(result.path("orderId").asText())
            || !"PROCESSED".equals(result.path("status").asText()) || !eventId.equals(result.path("eventId").asText()))
            throw new IllegalStateException("AppSync publication was not acknowledged");
    }
}
