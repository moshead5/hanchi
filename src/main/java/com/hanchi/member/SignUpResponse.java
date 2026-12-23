package com.hanchi.member;

public record SignUpResponse(Long memberId, String email, String name) {

    static SignUpResponse from(Member member) {
        return new SignUpResponse(member.getId(), member.getEmail(), member.getName());
    }
}
