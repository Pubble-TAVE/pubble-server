package com.pubble.pubble_server.domain.member.service;

import com.pubble.pubble_server.domain.member.dto.RegisterMemberRequest;
import com.pubble.pubble_server.domain.member.dto.RegisterMemberResponse;
import com.pubble.pubble_server.domain.member.dto.MemberResponse;
import com.pubble.pubble_server.domain.member.dto.UpdateMemberRequest;
import com.pubble.pubble_server.domain.member.entity.Member;
import com.pubble.pubble_server.domain.member.exception.CurrentMemberNotFoundException;
import com.pubble.pubble_server.domain.member.exception.EmailAlreadyExistsException;
import com.pubble.pubble_server.domain.member.exception.MemberAlreadyWithdrawnException;
import com.pubble.pubble_server.domain.member.exception.PasswordMismatchException;
import com.pubble.pubble_server.domain.member.repository.MemberRepository;
import com.pubble.pubble_server.domain.member.repository.RefreshTokenRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

// 회원 생성과 회원 정보 관리를 담당하는 서비스
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MemberService {

    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenRepository refreshTokenRepository;

    // 이메일 중복과 비밀번호 일치를 확인한 뒤 신규 회원을 생성한다
    @Transactional
    public RegisterMemberResponse register(RegisterMemberRequest request) {
        if (!request.password().equals(request.passwordConfirm())) {
            throw new PasswordMismatchException();
        }
        if (memberRepository.existsByEmail(request.email())) {
            throw new EmailAlreadyExistsException();
        }

        Member member = Member.create(request.email(), passwordEncoder.encode(request.password()), request.nickname());
        try {
            return RegisterMemberResponse.from(memberRepository.saveAndFlush(member));
        } catch (DataIntegrityViolationException e) {
            throw new EmailAlreadyExistsException();
        }
    }

    // 인증된 회원의 기본 정보를 조회한다
    public MemberResponse getMyInfo(Long memberId) {
        Member member = memberRepository.findByIdAndDeletedAtIsNull(memberId)
                .orElseThrow(CurrentMemberNotFoundException::new);
        return MemberResponse.from(member);
    }

    // 인증된 회원의 닉네임을 변경한다
    @Transactional
    public MemberResponse updateMyInfo(Long memberId, UpdateMemberRequest request) {
        Member member = memberRepository.findByIdAndDeletedAtIsNull(memberId)
                .orElseThrow(CurrentMemberNotFoundException::new);
        member.updateNickname(request.nickname());
        return MemberResponse.from(member);
    }

    // 회원을 soft delete하고 저장된 로그인 세션을 폐기한다
    @Transactional
    public void withdraw(Long memberId) {
        Member member = memberRepository.findById(memberId).orElseThrow(CurrentMemberNotFoundException::new);
        if (member.getDeletedAt() != null) {
            throw new MemberAlreadyWithdrawnException();
        }
        member.withdraw(LocalDateTime.now());
        refreshTokenRepository.deleteById(memberId);
    }
}
