package com.hanchi.member;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ChangeMyInfoRequest(
        @Schema(description = "새 이름. 앞뒤 공백을 뺀 2~50자", example = "김성원")
        @NotNull(message = "이름을 입력해 주세요.")
        @Size(min = 2, max = 50, message = "이름은 2~50자입니다.")
        String name) {

    public ChangeMyInfoRequest {
        name = name == null ? null : name.strip();
    }
}
