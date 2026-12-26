package com.laptopstore.common.exception;

import org.springframework.http.HttpStatus;

/** Public HTTP contract. Only use messages safe to show to a client. */
public interface ErrorCode {
    HttpStatus status();
    String code();
    String message();
}
