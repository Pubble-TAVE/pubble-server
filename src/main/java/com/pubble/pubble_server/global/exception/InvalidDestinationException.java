package com.pubble.pubble_server.global.exception;

public class InvalidDestinationException extends BusinessException {

    public InvalidDestinationException() {
        super(ErrorCode.INVALID_DESTINATION);
    }
}
