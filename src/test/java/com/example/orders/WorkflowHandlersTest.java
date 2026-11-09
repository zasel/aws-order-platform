package com.example.orders;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.LambdaLogger;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class WorkflowHandlersTest {
    private OrderRepository repository;
    private Context context;
    private LambdaLogger logger;
    private OrderValidationHandler validation;
    private final PaymentSimulationHandler payment = new PaymentSimulationHandler();

    @BeforeEach void setup() {
        repository = mock(OrderRepository.class);
        context = mock(Context.class);
        logger = mock(LambdaLogger.class);
        when(context.getLogger()).thenReturn(logger);
        when(context.getAwsRequestId()).thenReturn("workflow-request");
        validation = new OrderValidationHandler(repository);
    }
    private Order order(String status) { return new Order("order-123", "customer", "product", 2, new BigDecimal("19.99"), status); }
    private Map<String, Object> paymentInput(String mode, int retry, int failures) {
        return Map.of("orderId", "order-123", "paymentMode", mode, "amount", "39.98", "retryCount", retry, "transientFailures", failures);
    }

    @ParameterizedTest @ValueSource(strings = {"PENDING", "PROCESSED"})
    void validatesEitherStreamLifecycleStatusWithoutWriting(String status) {
        when(repository.find("order-123")).thenReturn(Optional.of(order(status)));
        var result = validation.handleRequest(Map.of("orderId", "order-123"), context);
        assertEquals(true, result.get("valid"));
        assertEquals("39.98", result.get("amount"));
        assertEquals("APPROVE", result.get("paymentMode"));
        verify(repository).find("order-123");
        verifyNoMoreInteractions(repository);
    }

    @Test void defaultsTransientFailuresToTwo() {
        when(repository.find("order-123")).thenReturn(Optional.of(order("PROCESSED")));
        var result = validation.handleRequest(Map.of("orderId", "order-123", "paymentMode", "TRANSIENT"), context);
        assertEquals(2, result.get("transientFailures"));
    }

    @Test void rejectsMissingOrInvalidInputBeforeReadingTable() {
        for (var input : java.util.List.<Map<String, Object>>of(Map.of(), Map.of("orderId", " "),
                Map.of("orderId", 1), Map.of("orderId", "id", "paymentMode", "UNKNOWN"),
                Map.of("orderId", "id", "transientFailures", -1), Map.of("orderId", "id", "transientFailures", 11),
                Map.of("orderId", "id", "transientFailures", 1.5))) {
            assertEquals(false, validation.handleRequest(input, context).get("valid"));
        }
        assertEquals(false, validation.handleRequest(null, context).get("valid"));
        verifyNoInteractions(repository);
    }

    @Test void missingOrderIsAValidationResultNotARetryableError() {
        when(repository.find("missing")).thenReturn(Optional.empty());
        assertEquals("ORDER_NOT_FOUND", validation.handleRequest(Map.of("orderId", "missing"), context).get("reason"));
    }

    @Test void malformedStoredOrderIsRejected() {
        when(repository.find("order-123")).thenReturn(Optional.of(new Order("order-123", "c", "p", 0, BigDecimal.ONE, "PROCESSED")));
        assertEquals(false, validation.handleRequest(Map.of("orderId", "order-123"), context).get("valid"));
    }

    @Test void storageErrorsAreLoggedWithoutPrivateMessageAndBecomeRetryable() {
        when(repository.find("order-123")).thenThrow(new RuntimeException("private customer information"));
        assertThrows(OrderValidationUnavailableException.class, () -> validation.handleRequest(Map.of("orderId", "order-123"), context));
        var capture = ArgumentCaptor.forClass(String.class);
        verify(logger).log(capture.capture());
        assertFalse(capture.getValue().contains("private customer information"));
        assertTrue(capture.getValue().contains("workflowValidationFailed"));
    }

    @Test void approvalIsDeterministicAcrossRetriesAndAmountFormatting() {
        var first = payment.handleRequest(paymentInput("APPROVE", 0, 0), context);
        var input = new HashMap<>(paymentInput("APPROVE", 3, 0)); input.put("amount", "39.9800");
        assertEquals(first, payment.handleRequest(input, context));
        assertEquals("APPROVED", first.get("status"));
        assertEquals(true, first.get("simulated"));
        assertTrue(first.get("simulationId").toString().startsWith("sim-"));
    }

    @Test void declineIsBusinessResultWithoutAnException() {
        assertEquals("DECLINED", payment.handleRequest(paymentInput("DECLINE", 0, 0), context).get("status"));
    }

    @Test void transientErrorsFollowProvidedWorkflowRetryCountWithoutMemory() {
        assertThrows(TransientPaymentException.class, () -> payment.handleRequest(paymentInput("TRANSIENT", 0, 2), context));
        assertThrows(TransientPaymentException.class, () -> new PaymentSimulationHandler().handleRequest(paymentInput("TRANSIENT", 1, 2), context));
        var result = new PaymentSimulationHandler().handleRequest(paymentInput("TRANSIENT", 2, 2), context);
        assertEquals("APPROVED", result.get("status"));
        assertEquals(result, payment.handleRequest(paymentInput("TRANSIENT", 3, 2), context));
    }

    @Test void permanentFailureThrowsImmediately() {
        assertThrows(PermanentPaymentException.class, () -> payment.handleRequest(paymentInput("FAIL", 0, 0), context));
    }

    @ParameterizedTest @ValueSource(strings = {"0", "-1", "NaN", "1e5", "", "not money"})
    void invalidAmountsAreNotApproved(String amount) {
        var input = new HashMap<>(paymentInput("APPROVE", 0, 0)); input.put("amount", amount);
        assertThrows(PermanentPaymentException.class, () -> payment.handleRequest(input, context));
    }

    @Test void missingRetryContextAndMalformedPaymentInputFailSafely() {
        var input = new HashMap<>(paymentInput("TRANSIENT", 0, 2)); input.remove("retryCount");
        assertThrows(PermanentPaymentException.class, () -> payment.handleRequest(input, context));
        assertThrows(PermanentPaymentException.class, () -> payment.handleRequest(null, context));
        input.put("retryCount", -1);
        assertThrows(PermanentPaymentException.class, () -> payment.handleRequest(input, context));
    }

    @Test void successfulPaymentLogHasCorrelationButNoAmountOrRawInput() throws Exception {
        payment.handleRequest(paymentInput("APPROVE", 0, 0), context);
        var capture = ArgumentCaptor.forClass(String.class);
        verify(logger).log(capture.capture());
        var json = Http.JSON.readTree(capture.getValue());
        assertEquals("workflow-request", json.get("requestId").asText());
        assertEquals("order-123", json.get("orderId").asText());
        assertEquals("APPROVED", json.get("outcome").asText());
        assertFalse(json.has("amount"));
    }
}
