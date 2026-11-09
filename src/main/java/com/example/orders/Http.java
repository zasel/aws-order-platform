package com.example.orders;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;

final class Http {
    static final ObjectMapper JSON = new ObjectMapper().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
        .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
    static APIGatewayV2HTTPResponse response(int status, Object body) {
        try {
            return APIGatewayV2HTTPResponse.builder().withStatusCode(status)
                .withHeaders(new java.util.HashMap<>(Map.of("Content-Type", "application/json")))
                .withBody(JSON.writeValueAsString(body)).build();
        } catch (Exception e) { throw new IllegalStateException("Cannot serialize response", e); }
    }
    static APIGatewayV2HTTPResponse error(int status, String message) {
        return response(status, Map.of("message", message));
    }
    static void log(Context context, String operation, int status, String orderId, Exception error) {
        try {
            var fields = new java.util.LinkedHashMap<String, Object>();
            fields.put("level", status >= 500 ? "ERROR" : "INFO");
            fields.put("requestId", context.getAwsRequestId());
            fields.put("operation", operation);
            fields.put("statusCode", status);
            if (orderId != null) fields.put("orderId", orderId);
            if (error != null) fields.put("errorType", error.getClass().getSimpleName());
            context.getLogger().log(JSON.writeValueAsString(fields) + "\n");
        } catch (Exception ignored) { /* Logging must not change an API outcome. */ }
    }
}
