package com.example.orders;

public final class TransientPaymentException extends RuntimeException {
    public TransientPaymentException() { super("Simulated transient payment failure"); }
}
