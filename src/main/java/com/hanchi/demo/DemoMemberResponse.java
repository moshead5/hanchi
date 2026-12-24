package com.hanchi.demo;

/** API 문서 화면의 로그인 칸에 미리 넣을 테스트 회원 */
public record DemoMemberResponse(String email, String password) {

    /** 비밀번호가 로그에 남지 않게 한다. */
    @Override
    public String toString() {
        return "DemoMemberResponse[email=" + email + "]";
    }
}
