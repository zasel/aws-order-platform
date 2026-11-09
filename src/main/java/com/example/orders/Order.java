package com.example.orders;

import java.math.BigDecimal;

public record Order(String orderId, String customerId, String productId, int quantity,
                    BigDecimal price, String status) {}
