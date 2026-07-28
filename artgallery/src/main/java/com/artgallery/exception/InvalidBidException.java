package com.artgallery.exception;

/**
 * Business-rule / validation failures specific to bid placement — the auction
 * exists (so it's not a 404), but the request itself is invalid: auction not
 * live, bid too low, missing required fields, user already highest bidder, etc.
 * Maps to HTTP 400 in GlobalExceptionHandler.
 */
public class InvalidBidException extends RuntimeException {
    public InvalidBidException(String message) {
        super(message);
    }
}