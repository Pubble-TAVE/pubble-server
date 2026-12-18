package com.pubble.pubble_server.domain.project.exception;

import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.ErrorCode;

public class ProjectAccessDeniedException extends BusinessException {

    public ProjectAccessDeniedException() {
        super(ErrorCode.PROJECT_ACCESS_DENIED);
    }
}
