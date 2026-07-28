package com.artgallery.exception;

/**
 * Thrown when a wallet operation is attempted without enough available balance.
 * Maps to HTTP 400 in GlobalExceptionHandler.
 */
public class InsufficientFundsException extends RuntimeException {
    public InsufficientFundsException(String message) {
        super(message);
    }
}