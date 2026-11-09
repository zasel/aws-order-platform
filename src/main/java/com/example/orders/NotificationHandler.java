package com.example.orders;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.SQSEvent;
import com.amazonaws.services.lambda.runtime.events.SQSBatchResponse;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Map;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.PublishRequest;

/** Standard SQS/SNS delivery is at least once; subscribers must tolerate duplicates. */
public final class NotificationHandler implements RequestHandler<SQSEvent, SQSBatchResponse> {
    private final SnsClient sns;
    private final String topicArn;

    public NotificationHandler() {
        this(SnsClient.builder().overrideConfiguration(config -> config
            .apiCallTimeout(java.time.Duration.ofSeconds(4))
            .apiCallAttemptTimeout(java.time.Duration.ofSeconds(2))).build(), System.getenv("NOTIFICATION_TOPIC_ARN"));
    }
    public NotificationHandler(SnsClient sns, String topicArn) { this.sns = sns; this.topicArn = topicArn; }

    @Override public SQSBatchResponse handleRequest(SQSEvent event, Context context) {
        var failures = new ArrayList<SQSBatchResponse.BatchItemFailure>();
        for (var record : event.getRecords()) {
            String messageId = record.getMessageId();
            if (messageId == null || messageId.isBlank())
                throw new IllegalArgumentException("SQS record has no messageId");
            var identifiers = new java.util.LinkedHashMap<String, String>();
            identifiers.put("messageId", messageId);
            if (record.getAttributes() != null && record.getAttributes().get("ApproximateReceiveCount") != null)
                identifiers.put("receiveCount", record.getAttributes().get("ApproximateReceiveCount"));
            try {
                JsonNode envelope = Http.JSON.readTree(record.getBody());
                if (envelope == null || !envelope.isObject()
                    || !"com.example.orders".equals(text(envelope, "source"))
                    || !"OrderProcessed".equals(text(envelope, "detail-type")))
                    throw new IllegalArgumentException("Unexpected EventBridge event");
                String eventId = text(envelope, "id");
                identifiers.put("eventId", eventId);
                var detail = envelope.get("detail");
                if (detail == null || !detail.isObject() || !"PROCESSED".equals(text(detail, "status")))
                    throw new IllegalArgumentException("Invalid event detail");
                String orderId = text(detail, "orderId");
                identifiers.put("orderId", orderId);
                if (orderId.length() > 256) throw new IllegalArgumentException("Invalid orderId");
                String payload = Http.JSON.writeValueAsString(Map.of("eventId", eventId,
                    "eventType", "OrderProcessed", "orderId", orderId, "status", "PROCESSED"));
                var result = sns.publish(PublishRequest.builder().topicArn(topicArn)
                    .subject("Order processed").message(payload).build());
                if (result == null || result.messageId() == null || result.messageId().isBlank())
                    throw new IllegalStateException("SNS publication not acknowledged");
                identifiers.put("snsMessageId", result.messageId());
                WorkerLog.write(context, "notificationPublished", identifiers, null);
            } catch (Exception failure) {
                WorkerLog.write(context, "notificationFailed", identifiers, failure);
                failures.add(new SQSBatchResponse.BatchItemFailure(messageId));
            }
        }
        return new SQSBatchResponse(failures);
    }

    private static String text(JsonNode node, String field) {
        var value = node.get(field);
        if (value == null || !value.isTextual() || value.textValue().isBlank())
            throw new IllegalArgumentException("Missing event field");
        return value.textValue();
    }
}
