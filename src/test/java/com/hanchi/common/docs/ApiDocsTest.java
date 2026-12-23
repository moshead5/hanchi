package com.hanchi.common.docs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hanchi.IntegrationTest;
import com.hanchi.auth.AuthService;
import com.hanchi.auth.LoginRequest;
import com.hanchi.member.MemberService;
import com.hanchi.member.SignUpRequest;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class ApiDocsTest extends IntegrationTest {

    @Autowired
    MemberService memberService;

    @Autowired
    AuthService authService;

    @Test
    @DisplayName("API 문서는 관리자만 볼 수 있다")
    void adminOnly() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isUnauthorized());
        mvc.perform(get("/v3/api-docs").header("Authorization", bearer("USER"))).andExpect(status().isForbidden());
        mvc.perform(get("/v3/api-docs").header("Authorization", bearer("ADMIN"))).andExpect(status().isOk());
        mvc.perform(get("/swagger-ui/index.html").header("Authorization", bearer("ADMIN")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("모든 API와 항목에 화면이 쓰는 설명이 있다")
    void everyApiIsDocumented() throws Exception {
        String docs = mvc.perform(get("/v3/api-docs").header("Authorization", bearer("ADMIN")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        Map<String, Map<String, Map<String, Object>>> paths = JsonPath.read(docs, "$.paths");

        assertThat(paths).isNotEmpty();
        paths.forEach((path, operations) -> operations.forEach((method, operation) -> {
            String api = method + " " + path;
            assertThat(operation).as(api).containsKeys("tags", "summary", "description", "x-permission");
            assertThat(((Map<?, ?>) operation.get("responses")).keySet())
                    .as(api + " 오류 응답")
                    .anySatisfy(code -> assertThat((String) code).startsWith("4"));
            if (operation.get("parameters") instanceof List<?> parameters) {
                assertThat(parameters).as(api + " 파라미터")
                        .allSatisfy(parameter -> assertThat(((Map<?, ?>) parameter).get("description")).isNotNull());
            }
        }));

        Map<String, Map<String, Map<String, Map<String, Object>>>> schemas =
                JsonPath.read(docs, "$.components.schemas");
        schemas.forEach((schema, body) -> body.get("properties").forEach((name, property) -> {
            assertThat(property).as(schema + "." + name).containsKey("description");
            boolean nested = property.containsKey("$ref") || property.containsKey("items");
            if (!nested) {
                assertThat(property).as(schema + "." + name).containsKey("example");
            }
        }));
    }

    @Test
    @DisplayName("오류 코드의 상태와 메시지가 문서 예시에 들어간다")
    void errorExamples() throws Exception {
        String login = "$.paths['/api/v1/auth/login'].post.responses";
        String logout = "$.paths['/api/v1/auth/logout'].post.responses";
        String examples = "['application/json'].examples";
        mvc.perform(get("/v3/api-docs").header("Authorization", bearer("ADMIN")))
                .andExpect(jsonPath(login + "['401'].content" + examples + ".LOGIN_FAILED.value.message")
                        .value("이메일 또는 비밀번호가 올바르지 않습니다."))
                .andExpect(jsonPath(login + "['403'].content" + examples + ".MEMBER_LOCKED").exists())
                .andExpect(jsonPath(login + "['401'].content" + examples + ".UNAUTHORIZED").doesNotExist())
                .andExpect(jsonPath(logout + "['401'].content" + examples + ".UNAUTHORIZED").exists())
                .andExpect(jsonPath("$.paths['/api/v1/auth/login'].post['x-permission']").value("PUBLIC"))
                .andExpect(jsonPath("$.paths['/api/v1/auth/logout'].post['x-permission']").value("MEMBER"))
                .andExpect(jsonPath("$.components.schemas.ErrorResponse.properties.traceId").exists());
    }

    private String bearer(String role) {
        String email = UUID.randomUUID() + "@example.com";
        memberService.signUp(new SignUpRequest(email, "passw0rd!", "김한치"));
        jdbc.sql("update member set role = ? where email = ?").param(role).param(email).update();
        return "Bearer " + authService.login(new LoginRequest(email, "passw0rd!")).accessToken();
    }
}
