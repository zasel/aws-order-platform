package com.example.orders;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

public final class CreateOrderHandler implements RequestHandler<APIGatewayV2HTTPEvent, APIGatewayV2HTTPResponse> {
    private final OrderRepository repository;
    public CreateOrderHandler() { this(new DynamoDbOrderRepository()); }
    public CreateOrderHandler(OrderRepository repository) { this.repository = repository; }

    @Override public APIGatewayV2HTTPResponse handleRequest(APIGatewayV2HTTPEvent event, Context context) {
        Order order;
        try {
            if (event == null || event.getBody() == null) throw new IllegalArgumentException();
            String body = Boolean.TRUE.equals(event.getIsBase64Encoded())
                ? new String(Base64.getDecoder().decode(event.getBody()), StandardCharsets.UTF_8) : event.getBody();
            JsonNode input = Http.JSON.readTree(body);
            if (input == null || !input.isObject()) throw new IllegalArgumentException();
            String customer = identifier(input.get("customerId"));
            String product = identifier(input.get("productId"));
            JsonNode quantity = input.get("quantity"), price = input.get("price");
            if (quantity == null || !quantity.isIntegralNumber() || !quantity.canConvertToInt() || quantity.intValue() <= 0
                || price == null || !price.isNumber()) throw new IllegalArgumentException();
            var amount = price.decimalValue();
            // DynamoDB numbers support up to 38 significant digits and a bounded exponent.
            var normalized = amount.stripTrailingZeros();
            int exponent = normalized.precision() - normalized.scale() - 1;
            if (amount.signum() <= 0 || normalized.precision() > 38 || exponent < -130 || exponent > 125)
                throw new IllegalArgumentException();
            order = new Order(UUID.randomUUID().toString(), customer, product, quantity.intValue(), amount, "PENDING");
        } catch (Exception e) {
            Http.log(context, "createOrder", 400, null, null);
            return Http.error(400, "Provide customerId and productId (1-256 characters), a positive integer quantity, and a positive numeric price supported by DynamoDB.");
        }
        try {
            repository.save(order);
            Http.log(context, "createOrder", 201, order.orderId(), null);
            var response = Http.response(201, order);
            response.getHeaders().put("Location", "/orders/" + order.orderId());
            return response;
        } catch (Exception e) {
            Http.log(context, "createOrder", 500, order.orderId(), e);
            return Http.error(500, "Unable to create order");
        }
    }

    private static String identifier(JsonNode value) {
        if (value == null || !value.isTextual() || value.textValue().isBlank() || value.textValue().length() > 256)
            throw new IllegalArgumentException();
        return value.textValue().strip();
    }
}
