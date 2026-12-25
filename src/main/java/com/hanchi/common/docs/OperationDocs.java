package com.hanchi.common.docs;

import com.hanchi.common.config.OpenApiConfig;
import com.hanchi.common.error.ErrorCode;
import com.hanchi.common.error.ErrorResponse;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import java.util.List;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;

/**
 * 오류 응답과 필요한 권한을 코드에서 읽어 API 문서에 넣는다. 문서에 같은 내용을 따로 적지 않게 하기 위해서다.
 * 권한은 관리자 화면이 읽을 수 있도록 x-permission에 PUBLIC, MEMBER, ADMIN, MERCHANT 중 하나로 넣는다.
 */
@Component
class OperationDocs implements OperationCustomizer, OpenApiCustomizer {

    private static final String ADMIN_PATH = "/api/v1/admin/";
    private static final String SCHEMA_NAME = ErrorResponse.class.getSimpleName();
    private static final String EXAMPLE_TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";

    @Override
    public Operation customize(Operation operation, HandlerMethod handlerMethod) {
        ApiErrors errors = handlerMethod.getMethodAnnotation(ApiErrors.class);
        if (errors != null) {
            for (ErrorCode code : errors.value()) {
                addError(operation, code);
            }
        }
        return operation;
    }

    @Override
    public void customise(OpenAPI openApi) {
        ModelConverters.getInstance().read(ErrorResponse.class)
                .forEach(openApi.getComponents()::addSchemas);
        openApi.getPaths().forEach(OperationDocs::addPermission);
    }

    private static void addPermission(String path, PathItem item) {
        for (Operation operation : item.readOperations()) {
            List<?> security = operation.getSecurity();
            boolean admin = path.startsWith(ADMIN_PATH);
            boolean authenticated = admin || (security != null && !security.isEmpty());
            boolean merchant = security != null && operation.getSecurity().stream()
                    .anyMatch(requirement -> requirement.containsKey(OpenApiConfig.MERCHANT));
            if (authenticated) {
                addError(operation, merchant ? ErrorCode.MERCHANT_KEY_INVALID : ErrorCode.UNAUTHORIZED);
            }
            if (admin) {
                addError(operation, ErrorCode.FORBIDDEN);
            }
            operation.addExtension("x-permission",
                    admin ? "ADMIN" : merchant ? "MERCHANT" : authenticated ? "MEMBER" : "PUBLIC");
        }
    }

    /** 같은 HTTP 상태를 쓰는 코드가 여럿이면 응답 하나에 예시를 나란히 넣는다. */
    private static void addError(Operation operation, ErrorCode code) {
        String status = String.valueOf(code.status().value());
        ApiResponse response = operation.getResponses().computeIfAbsent(status, key -> new ApiResponse()
                .description(code.status().getReasonPhrase())
                .content(new Content().addMediaType("application/json",
                        new MediaType().schema(new Schema<>().$ref(SCHEMA_NAME)))));
        response.getContent().get("application/json").addExamples(code.name(), new Example()
                .summary(code.message())
                .value(new ErrorResponse(code.name(), code.message(), EXAMPLE_TRACE_ID)));
    }
}
