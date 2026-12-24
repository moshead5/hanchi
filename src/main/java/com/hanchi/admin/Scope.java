package com.hanchi.admin;

import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import java.util.List;

/**
 * 관리자가 볼 수 있는 회원. 체험 관리자는 누구나 될 수 있으므로 테스트 회원만 본다.
 *
 * @param trial 체험이면 true. 관리자가 직접 쓴 글과 이름도 가린다
 */
record Scope(boolean trial, List<Long> visibleIds) {

    static final Scope EVERYONE = new Scope(false, List.of());

    static Scope trial(List<Long> visibleIds) {
        return new Scope(true, visibleIds);
    }

    boolean everyone() {
        return !trial;
    }

    /** 볼 수 없는 회원은 없는 것과 똑같이 응답한다. */
    void require(Long memberId, ErrorCode notFound) {
        if (trial && !visibleIds.contains(memberId)) {
            throw new BusinessException(notFound);
        }
    }
}
