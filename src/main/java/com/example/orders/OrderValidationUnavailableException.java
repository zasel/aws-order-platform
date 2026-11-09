package com.example.orders;

public final class OrderValidationUnavailableException extends RuntimeException {
    public OrderValidationUnavailableException() { super("Order validation could not read the order"); }
}
