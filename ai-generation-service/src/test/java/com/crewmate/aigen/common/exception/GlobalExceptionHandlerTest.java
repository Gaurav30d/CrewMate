package com.crewmate.aigen.common.exception;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new TestExceptionController())
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void preservesCustomStatusOnAiGenerationExceptionDefaultsTo502AndMapsDomainValidationTo400() throws Exception {
        mockMvc.perform(get("/test/errors").param("type", "forbidden"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("Missing YouTube permissions"));

        mockMvc.perform(get("/test/errors").param("type", "conflict"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Reconnect account"));

        mockMvc.perform(get("/test/errors").param("type", "unavailable"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.message").value("Upstream temporarily unavailable"));

        mockMvc.perform(get("/test/errors").param("type", "default-ai"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502))
                .andExpect(jsonPath("$.message").value("Default provider error"));

        mockMvc.perform(get("/test/errors").param("type", "invalid-request"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Reporting data is not yet available"));

        mockMvc.perform(get("/test/errors").param("type", "invalid-ideation"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Provide creator instructions or profile context first"));
    }

    @Test
    void unexpectedIllegalArgumentExceptionIsNotConvertedToHttp400() throws Exception {
        mockMvc.perform(get("/test/errors").param("type", "unexpected-illegal-arg"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.message").value("An unexpected error occurred"));
    }

    @RestController
    private static class TestExceptionController {

        @GetMapping("/test/errors")
        void throwError(@RequestParam("type") String type) {
            switch (type) {
                case "forbidden" -> throw new AiGenerationException(HttpStatus.FORBIDDEN, "Missing YouTube permissions");
                case "conflict" -> throw new AiGenerationException(HttpStatus.CONFLICT, "Reconnect account");
                case "unavailable" -> throw new AiGenerationException(HttpStatus.SERVICE_UNAVAILABLE, "Upstream temporarily unavailable");
                case "default-ai" -> throw new AiGenerationException("Default provider error");
                case "invalid-request" -> throw new InvalidAnalyticsRequestException("Reporting data is not yet available");
                case "invalid-ideation" -> throw new InvalidIdeationRequestException("Provide creator instructions or profile context first");
                case "unexpected-illegal-arg" -> throw new IllegalArgumentException("Internal secret invariant broken");
                default -> throw new IllegalStateException("Unhandled test case");
            }
        }
    }
}
