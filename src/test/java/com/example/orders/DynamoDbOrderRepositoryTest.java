package com.example.orders;

import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DynamoDbOrderRepositoryTest {
    private final DynamoDbClient client = mock(DynamoDbClient.class, CALLS_REAL_METHODS);
    private final DynamoDbOrderRepository repository = new DynamoDbOrderRepository(client, "Orders");
    @Test void savesNumericAttributesAndPreventsOverwrite() {
        doReturn(PutItemResponse.builder().build()).when(client).putItem(any(PutItemRequest.class));
        repository.save(new Order("id", "c", "p", 2, new BigDecimal("19.99"), "PENDING"));
        var request = ArgumentCaptor.forClass(PutItemRequest.class);
        verify(client).putItem(request.capture());
        assertEquals("Orders", request.getValue().tableName());
        assertEquals("attribute_not_exists(orderId)", request.getValue().conditionExpression());
        assertEquals("19.99", request.getValue().item().get("price").n());
        assertEquals("2", request.getValue().item().get("quantity").n());
        assertEquals("PENDING", request.getValue().item().get("status").s());
    }
    @Test void readsUsingPartitionKeyAndStrongConsistency() {
        doReturn(GetItemResponse.builder().item(Map.of(
            "orderId", s("id"), "customerId", s("c"), "productId", s("p"), "status", s("PENDING"),
            "quantity", AttributeValue.builder().n("2").build(), "price", AttributeValue.builder().n("19.99").build())).build()).when(client).getItem(any(GetItemRequest.class));
        assertEquals(new BigDecimal("19.99"), repository.find("id").orElseThrow().price());
        var request = ArgumentCaptor.forClass(GetItemRequest.class);
        verify(client).getItem(request.capture());
        assertEquals("Orders", request.getValue().tableName());
        assertTrue(request.getValue().consistentRead());
        assertEquals(Map.of("orderId", s("id")), request.getValue().key());
    }
    @Test void emptyItemMeansMissingOrder() {
        doReturn(GetItemResponse.builder().build()).when(client).getItem(any(GetItemRequest.class));
        assertTrue(repository.find("missing").isEmpty());
    }
    private static AttributeValue s(String value) { return AttributeValue.builder().s(value).build(); }
}

