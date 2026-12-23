-- 기본 콜레이션은 á와 a를 같은 글자로 본다. 글자만 바꿔 같은 회원의 로그인 실패 횟수 제한을 피할 수 있으므로 정확히 비교한다.
-- 이메일은 애플리케이션이 소문자로 바꿔 저장하므로 대소문자만 다른 중복 가입은 계속 막힌다.
ALTER TABLE member
    MODIFY email VARCHAR(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL;
