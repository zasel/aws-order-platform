package com.example.orders;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;

public final class GetOrderHandler implements RequestHandler<APIGatewayV2HTTPEvent, APIGatewayV2HTTPResponse> {
    private final OrderRepository repository;
    public GetOrderHandler() { this(new DynamoDbOrderRepository()); }
    public GetOrderHandler(OrderRepository repository) { this.repository = repository; }

    @Override public APIGatewayV2HTTPResponse handleRequest(APIGatewayV2HTTPEvent event, Context context) {
        String id = event == null || event.getPathParameters() == null ? null : event.getPathParameters().get("orderId");
        if (id == null || id.isBlank() || id.length() > 256) {
            Http.log(context, "getOrder", 400, null, null);
            return Http.error(400, "orderId is required and must be at most 256 characters");
        }
        try {
            var order = repository.find(id);
            int status = order.isPresent() ? 200 : 404;
            Http.log(context, "getOrder", status, id, null);
            return order.map(value -> Http.response(200, value)).orElseGet(() -> Http.error(404, "Order not found"));
        } catch (Exception e) {
            Http.log(context, "getOrder", 500, id, e);
            return Http.error(500, "Unable to retrieve order");
        }
    }
}
