package com.example.orders;

public interface OrderUpdatePublisher {
    void publish(Order order, String eventId, String updatedAt) throws Exception;
}
