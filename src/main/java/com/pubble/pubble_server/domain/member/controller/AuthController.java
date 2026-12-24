package com.pubble.pubble_server.domain.member.controller;

import com.pubble.pubble_server.domain.member.dto.LoginRequest;
import com.pubble.pubble_server.domain.member.dto.LoginResponse;
import com.pubble.pubble_server.domain.member.dto.LogoutRequest;
import com.pubble.pubble_server.domain.member.dto.ReissueTokenRequest;
import com.pubble.pubble_server.domain.member.dto.RegisterMemberRequest;
import com.pubble.pubble_server.domain.member.dto.RegisterMemberResponse;
import com.pubble.pubble_server.domain.member.dto.TokenResponse;
import com.pubble.pubble_server.domain.member.service.AuthService;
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

// 회원가입과 토큰 인증 API 컨트롤러
@Tag(name = "Auth", description = "인증 API")
@RestController
@RequiredArgsConstructor
public class AuthController {

    private final MemberService memberService;
    private final AuthService authService;

    @Operation(summary = "회원가입", description = "이메일과 비밀번호로 서비스 계정을 생성한다.")
    @PostMapping("/api/auth/register")
    public ResponseEntity<ApiResponse<RegisterMemberResponse>> register(
            @Valid @RequestBody RegisterMemberRequest request) {
        SuccessCode successCode = SuccessCode.MEMBER_REGISTER_SUCCESS;
        return ResponseEntity.status(successCode.getStatus())
                .body(ApiResponse.success(successCode, memberService.register(request)));
    }

    @Operation(summary = "로그인", description = "이메일과 비밀번호를 확인하고 Access·Refresh Token을 발급한다.")
    @PostMapping("/api/auth/login")
    public ResponseEntity<ApiResponse<LoginResponse>> login(@Valid @RequestBody LoginRequest request) {
        SuccessCode successCode = SuccessCode.AUTH_LOGIN_SUCCESS;
        return ResponseEntity.status(successCode.getStatus())
                .body(ApiResponse.success(successCode, authService.login(request)));
    }

    @Operation(summary = "로그아웃", description = "저장된 Refresh Token을 삭제한다.")
    @PostMapping("/api/auth/logout")
    public ResponseEntity<Void> logout(@Valid @RequestBody LogoutRequest request) {
        authService.logout(request);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "토큰 재발급", description = "유효한 Refresh Token을 새 Access·Refresh Token으로 교체한다.")
    @PostMapping("/api/auth/token/refresh")
    public ResponseEntity<ApiResponse<TokenResponse>> reissue(@Valid @RequestBody ReissueTokenRequest request) {
        SuccessCode successCode = SuccessCode.AUTH_TOKEN_REISSUE_SUCCESS;
        return ResponseEntity.status(successCode.getStatus())
                .body(ApiResponse.success(successCode, authService.reissue(request)));
    }
}
