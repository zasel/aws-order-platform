package com.example.orders;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Pure simulation: no payment provider, charges, writes, or persistent attempt counters. */
public final class PaymentSimulationHandler implements RequestHandler<Map<String, Object>, Map<String, Object>> {
    @Override public Map<String, Object> handleRequest(Map<String, Object> input, Context context) {
        String orderId;
        String mode;
        String amount;
        int retryCount;
        int failures;
        try {
            var json = Http.JSON.valueToTree(input);
            if (json == null || !json.isObject()) throw new IllegalArgumentException();
            for (String field : Set.of("orderId", "paymentMode", "amount"))
                if (!json.path(field).isTextual() || json.path(field).asText().isBlank()) throw new IllegalArgumentException();
            orderId = json.get("orderId").asText();
            mode = json.get("paymentMode").asText();
            if (orderId.length() > 256 || !Set.of("APPROVE", "DECLINE", "TRANSIENT", "FAIL").contains(mode))
                throw new IllegalArgumentException();
            String rawAmount = json.get("amount").asText();
            if (rawAmount.length() > 256 || !rawAmount.matches("[0-9]+(\\.[0-9]+)?")) throw new IllegalArgumentException();
            var number = new BigDecimal(rawAmount);
            if (number.signum() <= 0) throw new IllegalArgumentException();
            amount = number.stripTrailingZeros().toPlainString();
            var retriesNode = json.get("retryCount");
            var failuresNode = json.get("transientFailures");
            if (retriesNode == null || !retriesNode.isIntegralNumber() || !retriesNode.canConvertToInt()
                || retriesNode.intValue() < 0 || failuresNode == null || !failuresNode.isIntegralNumber()
                || !failuresNode.canConvertToInt() || failuresNode.intValue() < 0 || failuresNode.intValue() > 10)
                throw new IllegalArgumentException();
            retryCount = retriesNode.intValue();
            failures = failuresNode.intValue();
        } catch (Exception invalid) {
            var error = new PermanentPaymentException();
            WorkerLog.write(context, "paymentSimulationInvalid", Map.of(), error);
            throw error;
        }
        if ("FAIL".equals(mode) || ("TRANSIENT".equals(mode) && retryCount < failures)) {
            RuntimeException error = "FAIL".equals(mode) ? new PermanentPaymentException() : new TransientPaymentException();
            WorkerLog.write(context, "paymentSimulationFailed", Map.of("orderId", orderId,
                "retryCount", Integer.toString(retryCount)), error);
            throw error;
        }
        String outcome = "DECLINE".equals(mode) ? "DECLINED" : "APPROVED";
        String simulationId = "sim-" + UUID.nameUUIDFromBytes((orderId + ":" + mode + ":" + amount).getBytes(StandardCharsets.UTF_8));
        WorkerLog.write(context, "paymentSimulated", Map.of("orderId", orderId,
            "simulationId", simulationId, "outcome", outcome, "retryCount", Integer.toString(retryCount)), null);
        return Map.of("orderId", orderId, "simulationId", simulationId, "status", outcome,
            "amount", amount, "simulated", true);
    }
}
