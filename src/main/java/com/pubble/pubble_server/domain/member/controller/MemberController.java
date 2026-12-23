package com.pubble.pubble_server.domain.member.controller;

import com.pubble.pubble_server.domain.member.dto.MemberResponse;
import com.pubble.pubble_server.domain.member.dto.UpdateMemberRequest;
import com.pubble.pubble_server.domain.member.service.MemberService;
import com.pubble.pubble_server.global.auth.CurrentMemberId;
import com.pubble.pubble_server.global.response.ApiResponse;
import com.pubble.pubble_server.global.response.SuccessCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

// 회원 정보 API 컨트롤러
@Tag(name = "Member", description = "회원 API")
@RestController
@RequiredArgsConstructor
public class MemberController {

    private final MemberService memberService;

    @Operation(summary = "내 정보 조회", description = "인증된 회원의 기본 정보를 조회한다.")
    @GetMapping("/api/users/me")
    public ResponseEntity<ApiResponse<MemberResponse>> getMyInfo(@CurrentMemberId Long memberId) {
        SuccessCode successCode = SuccessCode.MEMBER_READ_SUCCESS;
        return ResponseEntity.status(successCode.getStatus())
                .body(ApiResponse.success(successCode, memberService.getMyInfo(memberId)));
    }

    @Operation(summary = "내 정보 수정", description = "인증된 회원의 닉네임을 변경한다.")
    @PatchMapping("/api/users/me")
    public ResponseEntity<ApiResponse<MemberResponse>> updateMyInfo(
            @CurrentMemberId Long memberId,
            @Valid @RequestBody UpdateMemberRequest request
    ) {
        SuccessCode successCode = SuccessCode.MEMBER_UPDATE_SUCCESS;
        return ResponseEntity.status(successCode.getStatus())
                .body(ApiResponse.success(successCode, memberService.updateMyInfo(memberId, request)));
    }

    @Operation(summary = "회원탈퇴", description = "인증된 회원을 soft delete하고 로그인 세션을 폐기한다.")
    @DeleteMapping("/api/users/me")
    public ResponseEntity<Void> withdraw(@CurrentMemberId Long memberId) {
        memberService.withdraw(memberId);
        return ResponseEntity.noContent().build();
    }
}
