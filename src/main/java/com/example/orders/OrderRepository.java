package com.example.orders;

import java.util.Optional;

public interface OrderRepository {
    void save(Order order);
    Optional<Order> find(String orderId);
}
