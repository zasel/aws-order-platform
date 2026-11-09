package com.example.orders;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.DynamodbEvent;
import com.amazonaws.services.lambda.runtime.events.StreamsEventResponse;
import java.util.List;
import java.util.Map;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemRequest;
import software.amazon.awssdk.services.eventbridge.EventBridgeClient;
import software.amazon.awssdk.services.eventbridge.model.PutEventsRequest;
import software.amazon.awssdk.services.eventbridge.model.PutEventsRequestEntry;

/** Publishes only after this invocation wins the conditional status transition. */
public final class OrderProcessorHandler implements RequestHandler<DynamodbEvent, StreamsEventResponse> {
    private final DynamoDbClient client;
    private final String table;
    private final EventBridgeClient events;
    private final String eventBus;

    public OrderProcessorHandler() {
        this(DynamoDbClient.create(), System.getenv("ORDERS_TABLE"),
            EventBridgeClient.builder().overrideConfiguration(config -> config
                .apiCallTimeout(java.time.Duration.ofSeconds(5))
                .apiCallAttemptTimeout(java.time.Duration.ofSeconds(2))).build(), System.getenv("ORDER_EVENT_BUS"));
    }

    public OrderProcessorHandler(DynamoDbClient client, String table, EventBridgeClient events, String eventBus) {
        this.client = client;
        this.table = table;
        this.events = events;
        this.eventBus = eventBus;
    }

    @Override public StreamsEventResponse handleRequest(DynamodbEvent event, Context context) {
        for (var record : event.getRecords()) {
            if (!"INSERT".equals(record.getEventName())) continue;
            String orderId = null;
            boolean updated = false;
            try {
                var image = record.getDynamodb().getNewImage();
                var status = image.get("status");
                if (status == null || !"PENDING".equals(status.getS())) continue;
                var id = record.getDynamodb().getKeys().get("orderId");
                if (id == null || id.getS() == null || id.getS().isBlank())
                    throw new IllegalArgumentException("Missing orderId key");
                orderId = id.getS();
                client.updateItem(UpdateItemRequest.builder().tableName(table)
                    .key(Map.of("orderId", string(orderId)))
                    .updateExpression("SET #status = :processed")
                    .conditionExpression("attribute_exists(orderId) AND #status = :pending")
                    .expressionAttributeNames(Map.of("#status", "status"))
                    .expressionAttributeValues(Map.of(":pending", string("PENDING"),
                        ":processed", string("PROCESSED"))).build());
                updated = true;
                var result = events.putEvents(PutEventsRequest.builder().entries(PutEventsRequestEntry.builder()
                    .eventBusName(eventBus).source("com.example.orders").detailType("OrderProcessed")
                    .detail(Http.JSON.writeValueAsString(Map.of("orderId", orderId, "status", "PROCESSED")))
                    .build()).build());
                if (result == null || (result.failedEntryCount() != null && result.failedEntryCount() > 0)
                    || result.entries().size() != 1 || result.entries().get(0).errorCode() != null
                    || result.entries().get(0).eventId() == null || result.entries().get(0).eventId().isBlank())
                    throw new IllegalStateException("OrderProcessed publication not acknowledged");
                WorkerLog.write(context, "orderEventPublished", Map.of("orderId", orderId,
                    "eventId", result.entries().get(0).eventId()), null);
                Http.log(context, "processOrder", 200, orderId, null);
            } catch (ConditionalCheckFailedException duplicateOrChanged) {
                // Already processed, deleted, or otherwise no longer PENDING: acknowledge safely.
                Http.log(context, "processOrderSkipped", 204, orderId, null);
            } catch (Exception failure) {
                if (updated) WorkerLog.write(context, "orderEventPublishFailed", Map.of("orderId", orderId), failure);
                else Http.log(context, "processOrder", 500, orderId, failure);
                String sequence = record.getDynamodb() == null ? null : record.getDynamodb().getSequenceNumber();
                if (sequence == null || sequence.isBlank())
                    throw new IllegalStateException("Cannot identify failed stream record", failure);
                // Stop at the first failure; Lambda retries this record and subsequent records.
                return new StreamsEventResponse(List.of(new StreamsEventResponse.BatchItemFailure(sequence)));
            }
        }
        return new StreamsEventResponse(List.of());
    }

    private static AttributeValue string(String value) { return AttributeValue.builder().s(value).build(); }
}
