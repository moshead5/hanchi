package com.hanchi.member;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record SignUpRequest(
        @Schema(description = "이메일 형식, 최대 100자", example = "a@example.com")
        @NotBlank(message = "이메일을 입력해 주세요.")
        @Email(message = "이메일 형식이 올바르지 않습니다.")
        @Size(max = 100, message = "이메일은 최대 100자입니다.")
        String email,

        @Schema(description = "8~64자, 영문과 숫자 포함. 공백과 한글은 쓸 수 없음", example = "passw0rd!")
        @NotNull(message = "비밀번호를 입력해 주세요.")
        @Pattern(regexp = SignUpRequest.PASSWORD_PATTERN,
                message = "비밀번호는 영문과 숫자를 포함한 8~64자이며, 공백과 한글은 쓸 수 없습니다.")
        String password,

        @Schema(description = "2~50자", example = "김성원")
        @NotBlank(message = "이름을 입력해 주세요.")
        @Size(min = 2, max = 50, message = "이름은 2~50자입니다.")
        String name) {

    /** BCrypt는 72바이트까지만 받는다. 64자가 72바이트를 넘지 않도록 ASCII 문자만 허용한다. */
    public static final String PASSWORD_PATTERN = "(?=.*[A-Za-z])(?=.*[0-9])[\\x21-\\x7E]{8,64}";

    /** 비밀번호가 로그에 남지 않게 한다. */
    @Override
    public String toString() {
        return "SignUpRequest[masked]";
    }
}
