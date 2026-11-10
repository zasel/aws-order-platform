package com.example.orders;

import java.math.BigDecimal;
import java.net.URI;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.auth.credentials.AwsSessionCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AppSyncPublisherTest {
    private final Order order = new Order("order-1", "customer", "product", 2, new BigDecimal("12.50"), "PROCESSED");
    private Map<String,Object> event() {
        return Map.of("source", "com.example.orders", "detail-type", "OrderProcessed", "id", "event-1",
            "time", "2026-11-09T12:00:00Z", "detail", Map.of("orderId", "order-1", "status", "PROCESSED"));
    }
    @Test void publishesFullStoredOrderAndDuplicateUsesSameEventIdentity() throws Exception {
        var repository = mock(OrderRepository.class); var publisher = mock(OrderUpdatePublisher.class);
        when(repository.find("order-1")).thenReturn(Optional.of(order));
        var handler = new AppSyncPublisherHandler(repository, publisher);
        handler.handleRequest(event(), null); handler.handleRequest(event(), null);
        verify(publisher, times(2)).publish(order, "event-1", "2026-11-09T12:00:00Z");
        verify(repository, never()).save(any());
    }
    @Test void missingOrderAndInvalidEventsFailWithoutPublishing() {
        var repository = mock(OrderRepository.class); var publisher = mock(OrderUpdatePublisher.class);
        when(repository.find(any())).thenReturn(Optional.empty());
        var handler = new AppSyncPublisherHandler(repository, publisher);
        assertThrows(IllegalStateException.class, () -> handler.handleRequest(event(), null));
        assertThrows(IllegalStateException.class, () -> handler.handleRequest(Map.of("source", "invalid"), null));
        verifyNoInteractions(publisher);
    }
    @Test void publicationFailurePropagatesForAsyncRetry() throws Exception {
        var repository = mock(OrderRepository.class); var publisher = mock(OrderUpdatePublisher.class);
        when(repository.find(any())).thenReturn(Optional.of(order));
        doThrow(new IllegalStateException("private upstream detail")).when(publisher).publish(any(), any(), any());
        var failure = assertThrows(IllegalStateException.class, () -> new AppSyncPublisherHandler(repository, publisher).handleRequest(event(), null));
        assertFalse(failure.getMessage().contains("private"));
    }
    private IamAppSyncPublisher client(IamAppSyncPublisher.Transport transport) {
        return new IamAppSyncPublisher(URI.create("https://example.appsync-api.us-east-1.amazonaws.com/graphql"), Region.US_EAST_1,
            StaticCredentialsProvider.create(AwsSessionCredentials.create("test-key", "test-secret", "test-session")), transport);
    }
    @Test void signsWithTemporaryRoleCredentialsAndUsesCompleteMutationSelection() throws Exception {
        client(request -> {
            assertEquals("POST", request.method());
            assertTrue(request.headers().firstValue("Authorization").orElseThrow().contains("/us-east-1/appsync/aws4_request"));
            assertEquals("test-session", request.headers().firstValue("X-Amz-Security-Token").orElseThrow());
            assertTrue(IamAppSyncPublisher.MUTATION.contains("orderId customerId productId quantity price status eventId updatedAt"));
            return new IamAppSyncPublisher.Response(200, "{\"data\":{\"publishOrderUpdate\":{\"orderId\":\"order-1\",\"status\":\"PROCESSED\",\"eventId\":\"event-1\"}}}");
        }).publish(order, "event-1", "2026-11-09T12:00:00Z");
    }
    @Test void rejectsHttpGraphqlAndMissingAcknowledgementFailures() {
        for (var response : new IamAppSyncPublisher.Response[] {new IamAppSyncPublisher.Response(403, "private"),
            new IamAppSyncPublisher.Response(200, "{\"errors\":[{\"message\":\"private\"}]}"), new IamAppSyncPublisher.Response(200, "{\"data\":null}")}) {
            var failure = assertThrows(IllegalStateException.class, () -> client(request -> response).publish(order,"event-1","2026-11-09T12:00:00Z"));
            assertFalse(failure.getMessage().contains("private"));
        }
    }
    @Test void rejectsUntrustedEndpoints() {
        assertThrows(IllegalArgumentException.class, () -> new IamAppSyncPublisher(URI.create("https://example.com/graphql"), Region.US_EAST_1, null, null));
    }
}
