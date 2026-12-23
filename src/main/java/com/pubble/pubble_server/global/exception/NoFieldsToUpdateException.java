package com.pubble.pubble_server.global.exception;

public class NoFieldsToUpdateException extends BusinessException {

    public NoFieldsToUpdateException() {
        super(ErrorCode.NO_FIELDS_TO_UPDATE);
    }
}
