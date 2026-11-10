package com.example.orders;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/** Independent fan-out subscriber; never changes the order or existing notification pipeline. */
public final class AppSyncPublisherHandler implements RequestHandler<Map<String, Object>, Void> {
    private final OrderRepository repository;
    private final OrderUpdatePublisher publisher;
    public AppSyncPublisherHandler() { this(new DynamoDbOrderRepository(), new IamAppSyncPublisher()); }
    public AppSyncPublisherHandler(OrderRepository repository, OrderUpdatePublisher publisher) {
        this.repository = repository; this.publisher = publisher;
    }

    @Override public Void handleRequest(Map<String, Object> input, Context context) {
        var ids = new LinkedHashMap<String, String>();
        try {
            JsonNode event = Http.JSON.valueToTree(input);
            if (event == null || !event.isObject() || !"com.example.orders".equals(text(event, "source"))
                || !"OrderProcessed".equals(text(event, "detail-type"))) throw new IllegalArgumentException("Unexpected event");
            String eventId = text(event, "id"); ids.put("eventId", eventId);
            String updatedAt = Instant.parse(text(event, "time")).toString();
            var detail = event.get("detail");
            if (detail == null || !detail.isObject() || !"PROCESSED".equals(text(detail, "status")))
                throw new IllegalArgumentException("Invalid order update");
            String orderId = text(detail, "orderId"); ids.put("orderId", orderId);
            if (orderId.length() > 256 || eventId.length() > 256) throw new IllegalArgumentException("Invalid event identifiers");
            var order = repository.find(orderId).orElseThrow(() -> new IllegalStateException("Order no longer exists"));
            if (!orderId.equals(order.orderId()) || !"PROCESSED".equals(order.status()))
                throw new IllegalStateException("Stored order is not processed");
            publisher.publish(order, eventId, updatedAt);
            WorkerLog.write(context, "appSyncUpdatePublished", ids, null);
            return null;
        } catch (Exception failure) {
            WorkerLog.write(context, "appSyncUpdateFailed", ids, failure);
            throw new IllegalStateException("Order dashboard update failed");
        }
    }

    private static String text(JsonNode json, String field) {
        var value = json.get(field);
        if (value == null || !value.isTextual() || value.textValue().isBlank()) throw new IllegalArgumentException("Missing event field");
        return value.textValue();
    }
}
