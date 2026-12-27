package com.pubble.pubble_server.global.exception;

public class InvalidStompRequestException extends BusinessException {

    public InvalidStompRequestException() {
        super(ErrorCode.INVALID_REQUEST);
    }
}
