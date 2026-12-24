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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class MemberServiceTest {

    @Mock
    private MemberRepository memberRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    private MemberService memberService;

    @BeforeEach
    void setUp() {
        memberService = new MemberService(memberRepository, passwordEncoder, refreshTokenRepository);
    }

    @Test
    void 회원가입시_비밀번호를_해싱하여_저장한다() {
        RegisterMemberRequest request = request("member@pubble.com", "password1234!", "password1234!", "퍼블이");
        given(memberRepository.existsByEmail(request.email())).willReturn(false);
        given(passwordEncoder.encode(request.password())).willReturn("encoded-password");
        given(memberRepository.saveAndFlush(any(Member.class))).willAnswer(invocation -> {
            Member member = invocation.getArgument(0);
            ReflectionTestUtils.setField(member, "id", 7L);
            return member;
        });

        RegisterMemberResponse response = memberService.register(request);

        ArgumentCaptor<Member> captor = ArgumentCaptor.forClass(Member.class);
        verify(memberRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getPassword()).isEqualTo("encoded-password");
        assertThat(response.memberId()).isEqualTo(7L);
        assertThat(response.email()).isEqualTo("member@pubble.com");
        assertThat(response.nickname()).isEqualTo("퍼블이");
    }

    @Test
    void 비밀번호_확인이_다르면_저장하지_않는다() {
        RegisterMemberRequest request = request("member@pubble.com", "password1234!", "different1234!", "퍼블이");

        assertThatThrownBy(() -> memberService.register(request)).isInstanceOf(PasswordMismatchException.class);
        verify(memberRepository, never()).existsByEmail(any());
        verify(memberRepository, never()).saveAndFlush(any());
    }

    @Test
    void 이미_가입된_이메일이면_예외() {
        RegisterMemberRequest request = request("member@pubble.com", "password1234!", "password1234!", "퍼블이");
        given(memberRepository.existsByEmail(request.email())).willReturn(true);

        assertThatThrownBy(() -> memberService.register(request)).isInstanceOf(EmailAlreadyExistsException.class);
        verify(passwordEncoder, never()).encode(any());
        verify(memberRepository, never()).saveAndFlush(any());
    }

    @Test
    void 동시_가입으로_이메일_유니크_제약이_충돌해도_중복_이메일_예외() {
        RegisterMemberRequest request = request("member@pubble.com", "password1234!", "password1234!", "퍼블이");
        given(memberRepository.existsByEmail(request.email())).willReturn(false);
        given(passwordEncoder.encode(request.password())).willReturn("encoded-password");
        given(memberRepository.saveAndFlush(any(Member.class))).willThrow(new DataIntegrityViolationException("duplicate"));

        assertThatThrownBy(() -> memberService.register(request)).isInstanceOf(EmailAlreadyExistsException.class);
    }

    @Test
    void 내_정보를_조회한다() {
        Member member = Member.create("member@pubble.com", "encoded-password", "퍼블이");
        ReflectionTestUtils.setField(member, "id", 7L);
        given(memberRepository.findByIdAndDeletedAtIsNull(7L)).willReturn(Optional.of(member));

        MemberResponse response = memberService.getMyInfo(7L);

        assertThat(response.memberId()).isEqualTo(7L);
        assertThat(response.email()).isEqualTo("member@pubble.com");
        assertThat(response.nickname()).isEqualTo("퍼블이");
    }

    @Test
    void 내_정보_조회시_회원이_없으면_예외() {
        given(memberRepository.findByIdAndDeletedAtIsNull(7L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> memberService.getMyInfo(7L)).isInstanceOf(CurrentMemberNotFoundException.class);
    }

    @Test
    void 내_닉네임을_수정한다() {
        Member member = Member.create("member@pubble.com", "encoded-password", "기존닉네임");
        ReflectionTestUtils.setField(member, "id", 7L);
        given(memberRepository.findByIdAndDeletedAtIsNull(7L)).willReturn(Optional.of(member));

        MemberResponse response = memberService.updateMyInfo(7L, new UpdateMemberRequest("새닉네임"));

        assertThat(member.getName()).isEqualTo("새닉네임");
        assertThat(response.nickname()).isEqualTo("새닉네임");
    }

    @Test
    void 내_정보_수정시_회원이_없으면_예외() {
        given(memberRepository.findByIdAndDeletedAtIsNull(7L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> memberService.updateMyInfo(7L, new UpdateMemberRequest("새닉네임")))
                .isInstanceOf(CurrentMemberNotFoundException.class);
    }

    @Test
    void 회원탈퇴시_삭제_시각을_기록하고_리프레시_토큰을_삭제한다() {
        Member member = Member.create("member@pubble.com", "encoded-password", "퍼블이");
        ReflectionTestUtils.setField(member, "id", 7L);
        given(memberRepository.findById(7L)).willReturn(Optional.of(member));

        memberService.withdraw(7L);

        assertThat(member.getDeletedAt()).isNotNull();
        verify(refreshTokenRepository).deleteById(7L);
    }

    @Test
    void 이미_탈퇴한_회원이면_중복_탈퇴_예외() {
        Member member = Member.create("member@pubble.com", "encoded-password", "퍼블이");
        ReflectionTestUtils.setField(member, "id", 7L);
        ReflectionTestUtils.setField(member, "deletedAt", java.time.LocalDateTime.now());
        given(memberRepository.findById(7L)).willReturn(Optional.of(member));

        assertThatThrownBy(() -> memberService.withdraw(7L)).isInstanceOf(MemberAlreadyWithdrawnException.class);
        verify(refreshTokenRepository, never()).deleteById(any());
    }

    private RegisterMemberRequest request(String email, String password, String passwordConfirm, String nickname) {
        return new RegisterMemberRequest(email, password, passwordConfirm, nickname, true, true);
    }
}
