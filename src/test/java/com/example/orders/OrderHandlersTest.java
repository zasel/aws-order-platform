package com.example.orders;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.LambdaLogger;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OrderHandlersTest {
    OrderRepository repository;
    Context context;
    LambdaLogger logger;
    static final String VALID = "{\"customerId\":\"c1\",\"productId\":\"p1\",\"quantity\":2,\"price\":19.99}";
    @BeforeEach void setup() {
        repository = mock(OrderRepository.class);
        context = mock(Context.class);
        logger = mock(LambdaLogger.class);
        when(context.getLogger()).thenReturn(logger);
        when(context.getAwsRequestId()).thenReturn("request-123");
    }
    APIGatewayV2HTTPEvent body(String body) { return APIGatewayV2HTTPEvent.builder().withBody(body).build(); }
    APIGatewayV2HTTPEvent path(String id) { return APIGatewayV2HTTPEvent.builder().withPathParameters(Map.of("orderId", id)).build(); }
    @Test void createsAndLogsOrder() throws Exception {
        var response = new CreateOrderHandler(repository).handleRequest(body(VALID), context);
        assertEquals(201, response.getStatusCode());
        var capture = ArgumentCaptor.forClass(Order.class);
        verify(repository).save(capture.capture());
        var order = capture.getValue();
        UUID.fromString(order.orderId());
        assertEquals("PENDING", order.status());
        assertEquals(new BigDecimal("19.99"), order.price());
        assertEquals(2, order.quantity());
        assertEquals("c1", order.customerId());
        assertEquals("p1", order.productId());
        assertEquals(order.orderId(), Http.JSON.readTree(response.getBody()).get("orderId").asText());
        assertEquals("/orders/" + order.orderId(), response.getHeaders().get("Location"));
        var log = ArgumentCaptor.forClass(String.class);
        verify(logger).log(log.capture());
        var json = Http.JSON.readTree(log.getValue());
        assertEquals("request-123", json.get("requestId").asText());
        assertEquals(201, json.get("statusCode").asInt());
        assertFalse(log.getValue().contains("customerId"));
    }
    @ParameterizedTest @ValueSource(strings = {"", "null", "[]", "{", "{}", "{} {}",
        "{\"customerId\":\" \",\"productId\":\"p\",\"quantity\":1,\"price\":1}",
        "{\"customerId\":1,\"productId\":\"p\",\"quantity\":1,\"price\":1}",
        "{\"customerId\":\"c\",\"productId\":null,\"quantity\":1,\"price\":1}",
        "{\"customerId\":\"c\",\"productId\":\"p\",\"quantity\":0,\"price\":1}",
        "{\"customerId\":\"c\",\"productId\":\"p\",\"quantity\":1.5,\"price\":1}",
        "{\"customerId\":\"c\",\"productId\":\"p\",\"quantity\":2147483648,\"price\":1}",
        "{\"customerId\":\"c\",\"productId\":\"p\",\"quantity\":1,\"price\":-1}",
        "{\"customerId\":\"c\",\"productId\":\"p\",\"quantity\":1,\"price\":\"2\"}",
        "{\"customerId\":\"c\",\"productId\":\"p\",\"quantity\":1,\"price\":1e126}"})
    void rejectsInvalidBodies(String input) {
        assertEquals(400, new CreateOrderHandler(repository).handleRequest(body(input), context).getStatusCode());
        verifyNoInteractions(repository);
    }
    @Test void supportsBase64() {
        var event = body(java.util.Base64.getEncoder().encodeToString(VALID.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        event.setIsBase64Encoded(true);
        assertEquals(201, new CreateOrderHandler(repository).handleRequest(event, context).getStatusCode());
    }
    @Test void rejectsMissingBodyAndPath() {
        assertEquals(400, new CreateOrderHandler(repository).handleRequest(body(null), context).getStatusCode());
        assertEquals(400, new GetOrderHandler(repository).handleRequest(body(null), context).getStatusCode());
        verifyNoInteractions(repository);
    }
    @Test void retrievesOrder() throws Exception {
        var order = new Order("id", "c", "p", 1, BigDecimal.ONE, "PENDING");
        when(repository.find("id")).thenReturn(Optional.of(order));
        var response = new GetOrderHandler(repository).handleRequest(path("id"), context);
        assertEquals(200, response.getStatusCode());
        assertEquals("PENDING", Http.JSON.readTree(response.getBody()).get("status").asText());
    }
    @Test void returnsNotFound() {
        when(repository.find("missing")).thenReturn(Optional.empty());
        assertEquals(404, new GetOrderHandler(repository).handleRequest(path("missing"), context).getStatusCode());
    }
    @Test void hidesStorageErrors() {
        doThrow(new RuntimeException("secret")).when(repository).save(any());
        when(repository.find("id")).thenThrow(new RuntimeException("secret"));
        var create = new CreateOrderHandler(repository).handleRequest(body(VALID), context);
        var get = new GetOrderHandler(repository).handleRequest(path("id"), context);
        assertEquals(500, create.getStatusCode());
        assertEquals(500, get.getStatusCode());
        assertFalse(create.getBody().contains("secret"));
        assertFalse(get.getBody().contains("secret"));
    }
}
