package com.example.orders;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;

public final class DynamoDbOrderRepository implements OrderRepository {
    private final DynamoDbClient client;
    private final String table;

    public DynamoDbOrderRepository() {
        this(DynamoDbClient.create(), System.getenv("ORDERS_TABLE"));
    }

    public DynamoDbOrderRepository(DynamoDbClient client, String table) {
        this.client = client;
        this.table = table;
    }

    private static AttributeValue string(String value) { return AttributeValue.builder().s(value).build(); }
    private static AttributeValue number(String value) { return AttributeValue.builder().n(value).build(); }

    @Override public void save(Order order) {
        client.putItem(builder -> builder.tableName(table)
            .conditionExpression("attribute_not_exists(orderId)")
            .item(Map.of("orderId", string(order.orderId()), "customerId", string(order.customerId()),
                "productId", string(order.productId()), "quantity", number(Integer.toString(order.quantity())),
                "price", number(order.price().toPlainString()), "status", string(order.status()))));
    }

    @Override public Optional<Order> find(String orderId) {
        var item = client.getItem(builder -> builder.tableName(table).consistentRead(true)
            .key(Map.of("orderId", string(orderId)))).item();
        if (item == null || item.isEmpty()) return Optional.empty();
        return Optional.of(new Order(item.get("orderId").s(), item.get("customerId").s(),
            item.get("productId").s(), Integer.parseInt(item.get("quantity").n()),
            new BigDecimal(item.get("price").n()), item.get("status").s()));
    }
}
