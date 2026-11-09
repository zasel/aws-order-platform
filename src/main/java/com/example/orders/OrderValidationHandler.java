package com.example.orders;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import java.util.Map;
import java.util.Set;

/** Reads an existing order without changing the stream-driven lifecycle. */
public final class OrderValidationHandler implements RequestHandler<Map<String, Object>, Map<String, Object>> {
    private final OrderRepository repository;
    public OrderValidationHandler() { this(new DynamoDbOrderRepository()); }
    public OrderValidationHandler(OrderRepository repository) { this.repository = repository; }

    @Override public Map<String, Object> handleRequest(Map<String, Object> input, Context context) {
        var json = Http.JSON.valueToTree(input);
        if (json == null || !json.isObject()) return invalid(context, "INVALID_INPUT");
        var id = json.get("orderId");
        if (id == null || !id.isTextual() || id.asText().isBlank() || id.asText().length() > 256)
            return invalid(context, "INVALID_ORDER_ID");
        String orderId = id.asText();
        var modeNode = json.get("paymentMode");
        String mode = modeNode == null ? "APPROVE" : modeNode.isTextual() ? modeNode.asText() : "";
        if (!Set.of("APPROVE", "DECLINE", "TRANSIENT", "FAIL").contains(mode))
            return invalid(context, "INVALID_PAYMENT_MODE");
        var failuresNode = json.get("transientFailures");
        int failures = "TRANSIENT".equals(mode) ? 2 : 0;
        if (failuresNode != null) {
            if (!failuresNode.isIntegralNumber() || !failuresNode.canConvertToInt()
                || failuresNode.intValue() < 0 || failuresNode.intValue() > 10)
                return invalid(context, "INVALID_TRANSIENT_FAILURES");
            failures = failuresNode.intValue();
        }
        try {
            var found = repository.find(orderId);
            if (found.isEmpty()) return invalid(context, "ORDER_NOT_FOUND");
            var order = found.get();
            if (!orderId.equals(order.orderId()) || !identifier(order.customerId()) || !identifier(order.productId())
                || order.quantity() <= 0 || order.price() == null || order.price().signum() <= 0
                || !Set.of("PENDING", "PROCESSED").contains(order.status() == null ? "" : order.status()))
                return invalid(context, "INVALID_STORED_ORDER");
            String amount = order.price().multiply(java.math.BigDecimal.valueOf(order.quantity()))
                .stripTrailingZeros().toPlainString();
            WorkerLog.write(context, "workflowOrderValidated", Map.of("orderId", orderId), null);
            return Map.of("valid", true, "orderId", orderId, "amount", amount,
                "paymentMode", mode, "transientFailures", failures);
        } catch (Exception failure) {
            WorkerLog.write(context, "workflowValidationFailed", Map.of("orderId", orderId), failure);
            throw new OrderValidationUnavailableException();
        }
    }

    private static boolean identifier(String value) { return value != null && !value.isBlank() && value.length() <= 256; }
    private static Map<String, Object> invalid(Context context, String reason) {
        WorkerLog.write(context, "workflowOrderInvalid", Map.of("reason", reason), null);
        return Map.of("valid", false, "reason", reason);
    }
}
