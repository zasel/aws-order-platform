package com.example.orders;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.LambdaLogger;
import com.amazonaws.services.lambda.runtime.events.DynamodbEvent;
import com.amazonaws.services.lambda.runtime.events.models.dynamodb.AttributeValue;
import com.amazonaws.services.lambda.runtime.events.models.dynamodb.StreamRecord;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;
import software.amazon.awssdk.services.dynamodb.model.DynamoDbException;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemRequest;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemResponse;
import software.amazon.awssdk.services.eventbridge.EventBridgeClient;
import software.amazon.awssdk.services.eventbridge.model.PutEventsRequest;
import software.amazon.awssdk.services.eventbridge.model.PutEventsResponse;
import software.amazon.awssdk.services.eventbridge.model.PutEventsResultEntry;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OrderProcessorHandlerTest {
    private DynamoDbClient client;
    private Context context;
    private EventBridgeClient events;
    private OrderProcessorHandler handler;

    @BeforeEach void setup() {
        client = mock(DynamoDbClient.class);
        context = mock(Context.class);
        when(context.getLogger()).thenReturn(mock(LambdaLogger.class));
        when(context.getAwsRequestId()).thenReturn("worker-request");
        events = mock(EventBridgeClient.class);
        when(events.putEvents(any(PutEventsRequest.class))).thenReturn(PutEventsResponse.builder()
            .failedEntryCount(0).entries(PutEventsResultEntry.builder().eventId("event-123").build()).build());
        handler = new OrderProcessorHandler(client, "aws-order-platform-dev-Orders", events, "test-orders-bus");
    }

    private DynamodbEvent.DynamodbStreamRecord record(String eventName, String status, String sequence) {
        var record = new DynamodbEvent.DynamodbStreamRecord();
        record.setEventName(eventName);
        var stream = new StreamRecord();
        stream.setSequenceNumber(sequence);
        stream.setKeys(Map.of("orderId", new AttributeValue().withS("order-123")));
        stream.setNewImage(Map.of("status", new AttributeValue().withS(status)));
        record.setDynamodb(stream);
        return record;
    }

    private DynamodbEvent event(DynamodbEvent.DynamodbStreamRecord... records) {
        var event = new DynamodbEvent();
        event.setRecords(List.of(records));
        return event;
    }

    @Test void processesPendingInsertWithAtomicCondition() throws Exception {
        var response = handler.handleRequest(event(record("INSERT", "PENDING", "100")), context);
        assertTrue(response.getBatchItemFailures().isEmpty());
        var capture = ArgumentCaptor.forClass(UpdateItemRequest.class);
        verify(client).updateItem(capture.capture());
        var request = capture.getValue();
        assertEquals("aws-order-platform-dev-Orders", request.tableName());
        assertEquals("order-123", request.key().get("orderId").s());
        assertEquals("SET #status = :processed", request.updateExpression());
        assertEquals("attribute_exists(orderId) AND #status = :pending", request.conditionExpression());
        assertEquals(Map.of("#status", "status"), request.expressionAttributeNames());
        assertEquals("PENDING", request.expressionAttributeValues().get(":pending").s());
        assertEquals("PROCESSED", request.expressionAttributeValues().get(":processed").s());
        var published = ArgumentCaptor.forClass(PutEventsRequest.class);
        var ordered = inOrder(client, events);
        ordered.verify(client).updateItem(any(UpdateItemRequest.class));
        ordered.verify(events).putEvents(published.capture());
        var entry = published.getValue().entries().get(0);
        assertEquals("test-orders-bus", entry.eventBusName());
        assertEquals("OrderProcessed", entry.detailType());
        assertEquals("com.example.orders", entry.source());
        assertEquals("order-123", Http.JSON.readTree(entry.detail()).get("orderId").asText());
        assertEquals("PROCESSED", Http.JSON.readTree(entry.detail()).get("status").asText());
    }

    @Test void duplicateDeliveryDoesNotRepeatTransition() {
        var pending = new AtomicBoolean(true);
        var transitions = new java.util.concurrent.atomic.AtomicInteger();
        when(client.updateItem(any(UpdateItemRequest.class))).thenAnswer(invocation -> {
            if (!pending.compareAndSet(true, false))
                throw ConditionalCheckFailedException.builder().message("Already processed").build();
            transitions.incrementAndGet();
            return UpdateItemResponse.builder().build();
        });
        var input = event(record("INSERT", "PENDING", "100"));
        assertTrue(handler.handleRequest(input, context).getBatchItemFailures().isEmpty());
        assertTrue(handler.handleRequest(input, context).getBatchItemFailures().isEmpty());
        assertEquals(1, transitions.get());
        verify(client, times(2)).updateItem(any(UpdateItemRequest.class));
        verify(events, times(1)).putEvents(any(PutEventsRequest.class));
    }

    @Test void conditionFailureIsAcknowledgedAndBatchContinues() {
        when(client.updateItem(any(UpdateItemRequest.class)))
            .thenThrow(ConditionalCheckFailedException.builder().build())
            .thenReturn(UpdateItemResponse.builder().build());
        assertTrue(handler.handleRequest(event(record("INSERT", "PENDING", "100"),
            record("INSERT", "PENDING", "101")), context).getBatchItemFailures().isEmpty());
        verify(client, times(2)).updateItem(any(UpdateItemRequest.class));
        verify(events, times(1)).putEvents(any(PutEventsRequest.class));
    }

    @Test void ignoresModifyRemoveAndNonPendingInsert() {
        assertTrue(handler.handleRequest(event(record("MODIFY", "PENDING", "1"),
            record("REMOVE", "PENDING", "2"), record("INSERT", "PROCESSED", "3")), context)
            .getBatchItemFailures().isEmpty());
        verifyNoInteractions(client);
        verify(events, never()).putEvents(any(PutEventsRequest.class));
    }

    @Test void storageFailureReturnsFirstFailedSequenceAndStopsBatch() {
        when(client.updateItem(any(UpdateItemRequest.class)))
            .thenReturn(UpdateItemResponse.builder().build())
            .thenThrow(DynamoDbException.builder().message("Storage unavailable").build());
        var response = handler.handleRequest(event(record("INSERT", "PENDING", "100"),
            record("INSERT", "PENDING", "101"), record("INSERT", "PENDING", "102")), context);
        assertEquals(1, response.getBatchItemFailures().size());
        assertEquals("101", response.getBatchItemFailures().get(0).getItemIdentifier());
        verify(client, times(2)).updateItem(any(UpdateItemRequest.class));
        verify(events, times(1)).putEvents(any(PutEventsRequest.class));
    }

    @Test void malformedPendingRecordIsRetriedInsteadOfAcknowledged() {
        var record = record("INSERT", "PENDING", "100");
        record.getDynamodb().setKeys(Map.of());
        var response = handler.handleRequest(event(record), context);
        assertEquals("100", response.getBatchItemFailures().get(0).getItemIdentifier());
        verifyNoInteractions(client);
    }

    @Test void failureWithoutSequenceThrowsToRetryWholeBatch() {
        var record = record("INSERT", "PENDING", null);
        record.getDynamodb().setKeys(Map.of());
        assertThrows(IllegalStateException.class, () -> handler.handleRequest(event(record), context));
    }

    @Test void emptyBatchSucceeds() {
        assertTrue(handler.handleRequest(event(), context).getBatchItemFailures().isEmpty());
        verifyNoInteractions(client);
    }

    @Test void putEventsEntryFailureReturnsStreamFailure() {
        when(events.putEvents(any(PutEventsRequest.class))).thenReturn(PutEventsResponse.builder()
            .failedEntryCount(1).entries(PutEventsResultEntry.builder().errorCode("InternalFailure").build()).build());
        var response = handler.handleRequest(event(record("INSERT", "PENDING", "100")), context);
        assertEquals("100", response.getBatchItemFailures().get(0).getItemIdentifier());
    }

    @Test void eventBridgeExceptionReturnsFailureButReplayCannotRecoverDualWriteGap() {
        when(client.updateItem(any(UpdateItemRequest.class))).thenReturn(UpdateItemResponse.builder().build())
            .thenThrow(ConditionalCheckFailedException.builder().build());
        when(events.putEvents(any(PutEventsRequest.class))).thenThrow(new RuntimeException("Connection failed"));
        var input = event(record("INSERT", "PENDING", "100"));
        assertEquals("100", handler.handleRequest(input, context).getBatchItemFailures().get(0).getItemIdentifier());
        assertTrue(handler.handleRequest(input, context).getBatchItemFailures().isEmpty());
        verify(events, times(1)).putEvents(any(PutEventsRequest.class));
    }

    @Test void unacknowledgedPublicationIsNotTreatedAsSuccess() {
        when(events.putEvents(any(PutEventsRequest.class))).thenReturn(PutEventsResponse.builder().failedEntryCount(0).build());
        assertEquals("100", handler.handleRequest(event(record("INSERT", "PENDING", "100")), context)
            .getBatchItemFailures().get(0).getItemIdentifier());
    }
}
