package com.example.orders;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.LambdaLogger;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Offline interpreter for the JSONPath Task/Choice/Retry/Catch subset used by the real ASL file.
 * It executes the actual handlers with mocked storage and virtual backoff (no sleeps).
 * It does not emulate AWS Lambda, IAM, deployment, timeouts, or the entire Step Functions service.
 */
class WorkflowBehaviorTest {
    private static JsonNode definition;
    @BeforeAll static void load() throws Exception {
        definition = Http.JSON.readTree(Path.of("statemachine/order-workflow.asl.json").toFile());
    }
    record Outcome(String terminal, ObjectNode data, Map<String, Integer> calls, List<String> states) {}

    private Outcome execute(Map<String, Object> input, OrderRepository repository) {
        var context = mock(Context.class);
        when(context.getLogger()).thenReturn(mock(LambdaLogger.class));
        when(context.getAwsRequestId()).thenReturn("offline-workflow");
        var validation = new OrderValidationHandler(repository);
        var payment = new PaymentSimulationHandler();
        ObjectNode data = Http.JSON.valueToTree(input);
        var calls = new HashMap<String, Integer>();
        var trace = new ArrayList<String>();
        String current = definition.get("StartAt").asText();
        for (int guard = 0; guard < 100; guard++) {
            trace.add(current);
            JsonNode state = definition.get("States").get(current);
            switch (state.get("Type").asText()) {
                case "Succeed", "Fail" -> { return new Outcome(current, data, calls, trace); }
                case "Choice" -> {
                    String next = state.get("Default").asText();
                    for (var choice : state.get("Choices")) {
                        var actual = at(data, choice.get("Variable").asText());
                        if ((choice.has("BooleanEquals") && actual.isBoolean() && actual.equals(choice.get("BooleanEquals")))
                            || (choice.has("StringEquals") && actual.isTextual() && actual.equals(choice.get("StringEquals")))) {
                            next = choice.get("Next").asText(); break;
                        }
                    }
                    current = next;
                }
                case "Task" -> {
                    int retryCount = 0;
                    var retrierCounts = new HashMap<Integer, Integer>();
                    boolean complete = false;
                    while (!complete) {
                        ObjectNode payload = data.deepCopy();
                        if (state.has("Parameters")) {
                            payload = Http.JSON.createObjectNode();
                            var fields = state.get("Parameters").fields();
                            while (fields.hasNext()) {
                                var field = fields.next();
                                String key = field.getKey();
                                if (key.endsWith(".$")) {
                                    String path = field.getValue().asText();
                                    payload.set(key.substring(0, key.length() - 2), "$$.State.RetryCount".equals(path)
                                        ? Http.JSON.valueToTree(retryCount) : at(data, path));
                                } else payload.set(key, field.getValue());
                            }
                        }
                        calls.merge(current, 1, Integer::sum);
                        try {
                            Map<String, Object> args = Http.JSON.convertValue(payload, new TypeReference<>() {});
                            Map<String, Object> result = switch (state.get("Resource").asText()) {
                                case "${ValidationFunctionArn}" -> validation.handleRequest(args, context);
                                case "${PaymentFunctionArn}" -> payment.handleRequest(args, context);
                                default -> throw new AssertionError("Unsupported task resource");
                            };
                            data.set(state.get("ResultPath").asText().substring(2), Http.JSON.valueToTree(result));
                            current = state.get("Next").asText();
                            complete = true;
                        } catch (RuntimeException failure) {
                            boolean retry = false;
                            JsonNode retriers = state.path("Retry");
                            for (int i = 0; i < retriers.size(); i++) {
                                var retrier = retriers.get(i);
                                if (!matches(retrier, failure)) continue;
                                int used = retrierCounts.getOrDefault(i, 0);
                                if (used < retrier.get("MaxAttempts").asInt()) {
                                    retrierCounts.put(i, used + 1); retryCount++; retry = true;
                                }
                                break;
                            }
                            if (retry) continue;
                            for (var catcher : state.path("Catch")) {
                                if (!matches(catcher, failure)) continue;
                                var error = Http.JSON.createObjectNode().put("Error", failure.getClass().getName());
                                data.set(catcher.get("ResultPath").asText().substring(2), error);
                                current = catcher.get("Next").asText(); complete = true; break;
                            }
                            if (!complete) throw failure;
                        }
                    }
                }
                default -> throw new AssertionError("Unsupported state type");
            }
        }
        throw new AssertionError("Workflow did not terminate");
    }

    private static JsonNode at(JsonNode root, String path) { return root.at(path.substring(1).replace('.', '/')); }
    private static boolean matches(JsonNode policy, RuntimeException failure) {
        for (var name : policy.get("ErrorEquals"))
            if (Set.of("States.ALL", "States.TaskFailed", failure.getClass().getName()).contains(name.asText())) return true;
        return false;
    }
    private OrderRepository orders() {
        var repository = mock(OrderRepository.class);
        when(repository.find("order-123")).thenReturn(Optional.of(new Order("order-123", "c", "p", 2, new BigDecimal("19.99"), "PROCESSED")));
        return repository;
    }

    @Test void approvedWorkflowReachesSucceedAndLeavesOrderUntouched() {
        var repo = orders();
        var result = execute(Map.of("orderId", "order-123", "paymentMode", "APPROVE"), repo);
        assertEquals("WorkflowSucceeded", result.terminal());
        assertEquals("APPROVED", result.data().at("/payment/status").asText());
        verify(repo).find("order-123"); verifyNoMoreInteractions(repo);
    }

    @Test void declinedWorkflowTakesChoiceToFailWithoutRetries() {
        var result = execute(Map.of("orderId", "order-123", "paymentMode", "DECLINE"), orders());
        assertEquals("PaymentDeclined", result.terminal());
        assertEquals(1, result.calls().get("SimulatePayment"));
    }

    @Test void transientSimulationRetriesAndThenSucceedsUsingContextInsteadOfUserRetryCount() {
        var result = execute(Map.of("orderId", "order-123", "paymentMode", "TRANSIENT", "transientFailures", 2, "retryCount", 99), orders());
        assertEquals("WorkflowSucceeded", result.terminal());
        assertEquals(3, result.calls().get("SimulatePayment"));
    }

    @Test void exhaustedTransientRetriesReachCatchAndFail() {
        var result = execute(Map.of("orderId", "order-123", "paymentMode", "TRANSIENT", "transientFailures", 4), orders());
        assertEquals("PaymentFailed", result.terminal());
        assertEquals(4, result.calls().get("SimulatePayment"));
        assertEquals(TransientPaymentException.class.getName(), result.data().at("/workflowError/Error").asText());
    }

    @Test void permanentFailureIsCaughtWithoutRetry() {
        var result = execute(Map.of("orderId", "order-123", "paymentMode", "FAIL"), orders());
        assertEquals("PaymentFailed", result.terminal());
        assertEquals(1, result.calls().get("SimulatePayment"));
    }

    @Test void invalidOrMissingOrderDoesNotInvokePayment() {
        var repo = orders(); when(repo.find("missing")).thenReturn(Optional.empty());
        for (var input : List.<Map<String, Object>>of(Map.of("orderId", "missing"), Map.of(),
                Map.of("orderId", "order-123", "paymentMode", "BAD"))) {
            var result = execute(input, repo);
            assertEquals("InvalidOrder", result.terminal());
            assertFalse(result.calls().containsKey("SimulatePayment"));
        }
    }

    @Test void validationStorageFailureExhaustsRetriesAndCatchesWithoutPayment() {
        var repo = orders(); when(repo.find("order-123")).thenThrow(new RuntimeException("unavailable"));
        var result = execute(Map.of("orderId", "order-123"), repo);
        assertEquals("ValidationFailed", result.terminal());
        assertEquals(3, result.calls().get("ValidateOrder"));
        assertFalse(result.calls().containsKey("SimulatePayment"));
    }

    @Test void aslGraphIsClosedReachableAndRetriesAreBounded() {
        var states = definition.get("States");
        var pending = new ArrayDeque<String>(); pending.add(definition.get("StartAt").asText());
        var visited = new HashSet<String>();
        while (!pending.isEmpty()) {
            String name = pending.remove(); assertTrue(states.has(name), "Missing state " + name);
            if (!visited.add(name)) continue;
            var state = states.get(name);
            for (String edge : List.of("Next", "Default")) if (state.has(edge)) pending.add(state.get(edge).asText());
            for (String edges : List.of("Choices", "Catch")) for (var edge : state.path(edges)) pending.add(edge.get("Next").asText());
            for (var retry : state.path("Retry")) {
                assertTrue(retry.get("MaxAttempts").asInt() > 0 && retry.get("MaxAttempts").asInt() <= 3);
                assertTrue(retry.get("IntervalSeconds").asInt() > 0);
                assertTrue(retry.get("BackoffRate").asDouble() >= 1);
            }
        }
        assertEquals(states.size(), visited.size());
        assertEquals("$$.State.RetryCount", states.path("SimulatePayment").path("Parameters").path("retryCount.$").asText());
    }
}
