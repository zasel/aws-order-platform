package com.example.orders;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.LambdaLogger;
import com.amazonaws.services.lambda.runtime.events.SQSEvent;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.PublishRequest;
import software.amazon.awssdk.services.sns.model.PublishResponse;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NotificationHandlerTest {
    private static final String VALID = """
        {"id":"event-123","source":"com.example.orders","detail-type":"OrderProcessed",
         "detail":{"orderId":"order-123","status":"PROCESSED"}}
        """;
    private SnsClient sns;
    private Context context;
    private LambdaLogger logger;
    private NotificationHandler handler;

    @BeforeEach void setup() {
        sns = mock(SnsClient.class);
        when(sns.publish(any(PublishRequest.class))).thenReturn(PublishResponse.builder().messageId("sns-123").build());
        logger = mock(LambdaLogger.class);
        context = mock(Context.class);
        when(context.getLogger()).thenReturn(logger);
        when(context.getAwsRequestId()).thenReturn("notification-request");
        handler = new NotificationHandler(sns, "arn:aws:sns:us-east-1:839325698735:test-notifications");
    }

    private SQSEvent.SQSMessage message(String id, String body) {
        var message = new SQSEvent.SQSMessage();
        message.setMessageId(id);
        message.setBody(body);
        return message;
    }
    private SQSEvent event(SQSEvent.SQSMessage... records) {
        var event = new SQSEvent();
        event.setRecords(List.of(records));
        return event;
    }

    @Test void publishesExpectedPayloadAndStructuredCorrelationLog() throws Exception {
        var input = message("m1", VALID);
        input.setAttributes(java.util.Map.of("ApproximateReceiveCount", "1"));
        assertTrue(handler.handleRequest(event(input), context).getBatchItemFailures().isEmpty());
        var request = ArgumentCaptor.forClass(PublishRequest.class);
        verify(sns).publish(request.capture());
        assertEquals("arn:aws:sns:us-east-1:839325698735:test-notifications", request.getValue().topicArn());
        var payload = Http.JSON.readTree(request.getValue().message());
        assertEquals("order-123", payload.get("orderId").asText());
        assertEquals("event-123", payload.get("eventId").asText());
        assertEquals("PROCESSED", payload.get("status").asText());
        assertEquals("OrderProcessed", payload.get("eventType").asText());
        var log = ArgumentCaptor.forClass(String.class);
        verify(logger).log(log.capture());
        var json = Http.JSON.readTree(log.getValue());
        assertEquals("notificationPublished", json.get("operation").asText());
        assertEquals("notification-request", json.get("requestId").asText());
        assertEquals("sns-123", json.get("snsMessageId").asText());
        assertEquals("m1", json.get("messageId").asText());
        assertEquals("1", json.get("receiveCount").asText());
    }

    @ParameterizedTest @ValueSource(strings = {"", "null", "[]", "{", "{}", "{} {}",
        "{\"id\":\"e\",\"source\":\"other\",\"detail-type\":\"OrderProcessed\",\"detail\":{\"orderId\":\"o\",\"status\":\"PROCESSED\"}}",
        "{\"id\":\"e\",\"source\":\"com.example.orders\",\"detail-type\":\"OtherEvent\"}",
        "{\"source\":\"com.example.orders\",\"detail-type\":\"OrderProcessed\",\"detail\":{\"orderId\":\"o\",\"status\":\"PROCESSED\"}}",
        "{\"id\":\"e\",\"source\":\"com.example.orders\",\"detail-type\":\"OrderProcessed\",\"detail\":{\"orderId\":\"o\",\"status\":\"PENDING\"}}",
        "{\"id\":\"e\",\"source\":\"com.example.orders\",\"detail-type\":\"OrderProcessed\",\"detail\":{\"orderId\":1,\"status\":\"PROCESSED\"}}"})
    void invalidMessagesAreRetriedNotPublished(String body) {
        var response = handler.handleRequest(event(message("bad", body)), context);
        assertEquals(1, response.getBatchItemFailures().size());
        assertEquals("bad", response.getBatchItemFailures().get(0).getItemIdentifier());
        verify(sns, never()).publish(any(PublishRequest.class));
    }

    @Test void mixedBatchReportsOnlyFailuresAndContinues() {
        when(sns.publish(any(PublishRequest.class)))
            .thenThrow(new RuntimeException("private downstream response"))
            .thenReturn(PublishResponse.builder().messageId("sns-2").build());
        var response = handler.handleRequest(event(message("invalid", "{}"), message("failed", VALID),
            message("success", VALID)), context);
        assertEquals(List.of("invalid", "failed"), response.getBatchItemFailures().stream()
            .map(item -> item.getItemIdentifier()).toList());
        verify(sns, times(2)).publish(any(PublishRequest.class));
        var logs = ArgumentCaptor.forClass(String.class);
        verify(logger, times(3)).log(logs.capture());
        assertFalse(String.join("", logs.getAllValues()).contains("private downstream response"));
    }

    @Test void missingSnsAcknowledgementIsRetried() {
        when(sns.publish(any(PublishRequest.class))).thenReturn(PublishResponse.builder().build());
        assertEquals("m1", handler.handleRequest(event(message("m1", VALID)), context)
            .getBatchItemFailures().get(0).getItemIdentifier());
    }

    @Test void duplicateQueueDeliveryCarriesSameEventIdButMayRepublish() throws Exception {
        handler.handleRequest(event(message("m1", VALID)), context);
        handler.handleRequest(event(message("m1", VALID)), context);
        var capture = ArgumentCaptor.forClass(PublishRequest.class);
        verify(sns, times(2)).publish(capture.capture());
        assertEquals(capture.getAllValues().get(0).message(), capture.getAllValues().get(1).message());
    }

    @Test void missingMessageIdFailsWholeBatch() {
        assertThrows(IllegalArgumentException.class, () -> handler.handleRequest(event(message(null, VALID)), context));
    }

    @Test void emptyBatchSucceeds() {
        assertTrue(handler.handleRequest(event(), context).getBatchItemFailures().isEmpty());
        verify(sns, never()).publish(any(PublishRequest.class));
    }
}
