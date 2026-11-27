package com.store.exception;

public class InsufficientStockException extends RuntimeException {

    public InsufficientStockException(String message) {
        super(message);
    }

    public InsufficientStockException(String productName, Object available, Object requested) {
        super(String.format("Insufficient stock for '%s': available=%s, requested=%s",
                productName, available, requested));
    }
}
