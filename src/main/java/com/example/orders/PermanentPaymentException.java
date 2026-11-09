package com.example.orders;

public final class PermanentPaymentException extends RuntimeException {
    public PermanentPaymentException() { super("Simulated payment failure or invalid simulation input"); }
}
