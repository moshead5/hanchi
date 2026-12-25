package com.hanchi.payment;

import io.swagger.v3.oas.annotations.media.Schema;

public record TrainLoginResponse(
        @Schema(description = "열면 제자리에 로그인되는 주소. 1분 안에 한 번만 쓸 수 있다.",
                example = "https://jejari.example.com/hanchi#code=9f2c...")
        String url) {
}
