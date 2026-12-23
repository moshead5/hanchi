package com.hanchi.common.docs;

import com.hanchi.common.error.ErrorCode;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * API가 반환할 수 있는 오류 코드를 문서에 적는다.
 * 인증이 필요한 API의 UNAUTHORIZED와 관리자 API의 FORBIDDEN은 자동으로 붙으므로 적지 않는다.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface ApiErrors {

    ErrorCode[] value();
}
