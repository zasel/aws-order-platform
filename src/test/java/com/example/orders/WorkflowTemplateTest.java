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

class WorkflowTemplateTest {
    private static JsonNode template;
    @BeforeAll static void load() throws Exception {
        template = new ObjectMapper(new YAMLFactory()).readTree(Path.of("template.yaml").toFile());
    }
    private JsonNode props(String name) { return template.path("Resources").path(name).path("Properties"); }
    private JsonNode statements(String role) { return props(role).path("Policies").get(0).path("PolicyDocument").path("Statement"); }
    private Set<String> strings(JsonNode array) { return StreamSupport.stream(array.spliterator(), false).map(JsonNode::asText).collect(Collectors.toSet()); }

    @Test void standardWorkflowHasNoAutomaticTriggerOrSensitiveExecutionLogPayload() {
        var workflow = props("OrderWorkflow");
        assertEquals("STANDARD", workflow.path("Type").asText());
        assertEquals("OrderWorkflowRole.Arn", workflow.path("Role").asText());
        assertFalse(workflow.has("Events"));
        assertFalse(props("OrderValidationFunction").has("Events"));
        assertFalse(props("PaymentSimulationFunction").has("Events"));
        assertEquals("ERROR", workflow.path("Logging").path("Level").asText());
        assertFalse(workflow.path("Logging").path("IncludeExecutionData").asBoolean(true));
    }

    @Test void validationCanReadOnlyOrdersAndPaymentCanOnlyWriteOwnLogs() {
        var validation = statements("ValidationRole");
        assertEquals(2, validation.size());
        assertEquals("dynamodb:GetItem", validation.get(0).path("Action").asText());
        assertEquals("OrdersTable.Arn", validation.get(0).path("Resource").asText());
        var payment = statements("PaymentRole");
        assertEquals(1, payment.size());
        assertEquals(Set.of("logs:CreateLogStream", "logs:PutLogEvents"), strings(payment.get(0).path("Action")));
        assertTrue(payment.get(0).path("Resource").asText().contains("${PaymentLogGroup}"));
        assertEquals("ValidationRole.Arn", props("OrderValidationFunction").path("Role").asText());
        assertEquals("PaymentRole.Arn", props("PaymentSimulationFunction").path("Role").asText());
    }

    @Test void stateMachineCanInvokeOnlyItsTwoTasksAndWildcardIsOnlyLogDelivery() {
        var policies = statements("OrderWorkflowRole");
        assertEquals(3, policies.size());
        assertEquals("lambda:InvokeFunction", policies.get(0).path("Action").asText());
        assertEquals(Set.of("OrderValidationFunction.Arn", "PaymentSimulationFunction.Arn"), strings(policies.get(0).path("Resource")));
        assertEquals(Set.of("logs:CreateLogStream", "logs:PutLogEvents"), strings(policies.get(1).path("Action")));
        assertTrue(policies.get(1).path("Resource").asText().contains("${WorkflowLogGroup}"));
        assertEquals(Set.of("logs:CreateLogDelivery", "logs:GetLogDelivery", "logs:UpdateLogDelivery",
            "logs:DeleteLogDelivery", "logs:ListLogDeliveries", "logs:PutResourcePolicy",
            "logs:DescribeResourcePolicies", "logs:DescribeLogGroups"), strings(policies.get(2).path("Action")));
        assertEquals("*", policies.get(2).path("Resource").asText());
        var trust = props("OrderWorkflowRole").path("AssumeRolePolicyDocument").path("Statement").get(0);
        assertEquals("states.amazonaws.com", trust.path("Principal").path("Service").asText());
        assertTrue(trust.path("Condition").path("ArnEquals").path("aws:SourceArn").asText().endsWith("${AWS::StackName}-order-workflow"));
    }

    @Test void aslErrorNamesAndResourcesMatchJavaHandlersAndTemplate() throws Exception {
        var workflow = props("OrderWorkflow");
        assertTrue(Path.of(workflow.get("DefinitionUri").asText()).toFile().isFile());
        assertEquals("OrderValidationFunction.Arn", workflow.path("DefinitionSubstitutions").path("ValidationFunctionArn").asText());
        assertEquals("PaymentSimulationFunction.Arn", workflow.path("DefinitionSubstitutions").path("PaymentFunctionArn").asText());
        var asl = Http.JSON.readTree(Path.of(workflow.get("DefinitionUri").asText()).toFile());
        var retries = strings(asl.path("States").path("SimulatePayment").path("Retry").get(0).path("ErrorEquals"));
        assertTrue(retries.contains(TransientPaymentException.class.getName()));
        assertFalse(retries.contains(PermanentPaymentException.class.getName()));
        assertTrue(template.path("Outputs").has("OrderWorkflowArn"));
    }
}
