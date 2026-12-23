package com.hanchi.member;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record SignUpRequest(
        @NotBlank(message = "이메일을 입력해 주세요.")
        @Email(message = "이메일 형식이 올바르지 않습니다.")
        @Size(max = 100, message = "이메일은 최대 100자입니다.")
        String email,

        // BCrypt는 72바이트까지만 받는다. 64자가 72바이트를 넘지 않도록 ASCII 문자만 허용한다.
        @NotNull(message = "비밀번호를 입력해 주세요.")
        @Pattern(regexp = "(?=.*[A-Za-z])(?=.*[0-9])[\\x21-\\x7E]{8,64}",
                message = "비밀번호는 영문과 숫자를 포함한 8~64자이며, 공백과 한글은 쓸 수 없습니다.")
        String password,

        @NotBlank(message = "이름을 입력해 주세요.")
        @Size(min = 2, max = 50, message = "이름은 2~50자입니다.")
        String name) {

    /** 비밀번호가 로그에 남지 않게 한다. */
    @Override
    public String toString() {
        return "SignUpRequest[masked]";
    }
}
