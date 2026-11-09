package com.example.orders;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.nio.file.Path;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NotificationTemplateTest {
    private static JsonNode template;
    @BeforeAll static void load() throws Exception {
        template = new ObjectMapper(new YAMLFactory()).readTree(Path.of("template.yaml").toFile());
    }
    private JsonNode props(String id) { return template.path("Resources").path(id).path("Properties"); }
    private Set<String> strings(JsonNode values) {
        return StreamSupport.stream(values.spliterator(), false).map(JsonNode::asText).collect(Collectors.toSet());
    }

    @Test void visibilityCoversConsumerTimeoutAndNoBatchDelay() {
        int timeout = props("NotificationFunction").path("Timeout").asInt();
        assertTrue(timeout > 0);
        assertTrue(props("NotificationQueue").path("VisibilityTimeout").asInt() >= timeout * 6);
        var mapping = props("NotificationFunction").path("Events").path("NotificationMessages").path("Properties");
        assertEquals(0, mapping.path("MaximumBatchingWindowInSeconds").asInt());
        assertEquals(Set.of("ReportBatchItemFailures"), strings(mapping.path("FunctionResponseTypes")));
        assertFalse(props("NotificationQueue").path("FifoQueue").asBoolean());
    }

    @Test void poisonMessagesHaveThreeReceivesAndLongerDlqRetention() {
        var queue = props("NotificationQueue");
        assertEquals(3, queue.path("RedrivePolicy").path("maxReceiveCount").asInt());
        assertEquals("NotificationDeadLetterQueue.Arn", queue.path("RedrivePolicy").path("deadLetterTargetArn").asText());
        assertTrue(props("NotificationDeadLetterQueue").path("MessageRetentionPeriod").asInt()
            > queue.path("MessageRetentionPeriod").asInt());
        assertEquals("byQueue", props("NotificationDeadLetterQueue").path("RedriveAllowPolicy").path("redrivePermission").asText());
        assertTrue(queue.path("SqsManagedSseEnabled").asBoolean());
    }

    @Test void eventBridgeRoutingAndQueuePolicyAreBoundToThisRule() {
        var rule = props("OrderProcessedRule");
        assertEquals(Set.of("OrderProcessed"), strings(rule.path("EventPattern").path("detail-type")));
        assertEquals(Set.of("com.example.orders"), strings(rule.path("EventPattern").path("source")));
        assertEquals("OrderEventBus", rule.path("EventBusName").asText());
        assertEquals("NotificationQueue.Arn", rule.path("Targets").get(0).path("Arn").asText());
        var statement = props("NotificationQueuePolicy").path("PolicyDocument").path("Statement").get(0);
        assertEquals("events.amazonaws.com", statement.path("Principal").path("Service").asText());
        assertEquals("sqs:SendMessage", statement.path("Action").asText());
        assertEquals("NotificationQueue.Arn", statement.path("Resource").asText());
        assertEquals("OrderProcessedRule.Arn", statement.path("Condition").path("ArnEquals").path("aws:SourceArn").asText());
    }

    @Test void notificationHasOnlyOwnQueueTopicAndLogPermissions() {
        var statements = props("NotificationRole").path("Policies").get(0).path("PolicyDocument").path("Statement");
        assertEquals(3, statements.size());
        assertEquals(Set.of("sqs:ReceiveMessage", "sqs:DeleteMessage", "sqs:GetQueueAttributes"), strings(statements.get(0).path("Action")));
        assertEquals("NotificationQueue.Arn", statements.get(0).path("Resource").asText());
        assertEquals("sns:Publish", statements.get(1).path("Action").asText());
        assertEquals("OrderNotificationTopic", statements.get(1).path("Resource").asText());
        for (var statement : statements) assertNotEquals("*", statement.path("Resource").asText());
        assertEquals("NotificationRole.Arn", props("NotificationFunction").path("Role").asText());
        assertFalse(props("OrderNotificationTopic").has("Subscription"));
        template.path("Resources").forEach(resource -> assertNotEquals("AWS::SNS::Subscription", resource.path("Type").asText()));
    }

    @Test void processorCanPublishOnlyToOwnBusAndModifyEventsStayFiltered() {
        var statements = props("ProcessorRole").path("Policies").get(0).path("PolicyDocument").path("Statement");
        var publishing = StreamSupport.stream(statements.spliterator(), false)
            .filter(statement -> "events:PutEvents".equals(statement.path("Action").asText())).toList();
        assertEquals(1, publishing.size());
        assertEquals("OrderEventBus.Arn", publishing.get(0).path("Resource").asText());
        assertEquals("OrderEventBus", props("OrderProcessorFunction").path("Environment").path("Variables").path("ORDER_EVENT_BUS").asText());
        var mapping = props("OrderProcessorFunction").path("Events").path("OrderInserted").path("Properties");
        assertEquals(Set.of("ReportBatchItemFailures"), strings(mapping.path("FunctionResponseTypes")));
        assertEquals("{\"eventName\":[\"INSERT\"]}", mapping.path("FilterCriteria").path("Filters").get(0).path("Pattern").asText());
    }
}
