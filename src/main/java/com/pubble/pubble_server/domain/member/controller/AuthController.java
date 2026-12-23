package com.pubble.pubble_server.domain.member.controller;

import com.pubble.pubble_server.domain.member.dto.RegisterMemberRequest;
import com.pubble.pubble_server.domain.member.dto.RegisterMemberResponse;
import com.pubble.pubble_server.domain.member.service.MemberService;
import com.pubble.pubble_server.global.response.ApiResponse;
import com.pubble.pubble_server.global.response.SuccessCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

// 회원가입 API 컨트롤러
@Tag(name = "Auth", description = "인증 API")
@RestController
@RequiredArgsConstructor
public class AuthController {

    private final MemberService memberService;

    @Operation(summary = "회원가입", description = "이메일과 비밀번호로 서비스 계정을 생성한다.")
    @PostMapping("/api/auth/register")
    public ResponseEntity<ApiResponse<RegisterMemberResponse>> register(
            @Valid @RequestBody RegisterMemberRequest request) {
        SuccessCode successCode = SuccessCode.MEMBER_REGISTER_SUCCESS;
        return ResponseEntity.status(successCode.getStatus())
                .body(ApiResponse.success(successCode, memberService.register(request)));
    }
}
