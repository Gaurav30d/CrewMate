package com.crewmate.aigen.service;

import com.crewmate.aigen.common.exception.AiGenerationException;
import com.crewmate.aigen.dto.GenerateScriptRequest;
import com.crewmate.aigen.dto.GenerateScriptResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ScriptGenerationServiceTest {

    private ChatModel chatModel;
    private ScriptGenerationService scriptGenerationService;

    @BeforeEach
    void setUp() {
        chatModel = mock(ChatModel.class);
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        ChatClient chatClient = ChatClient.create(chatModel);
        scriptGenerationService = new ScriptGenerationService(chatClient, new ScriptPromptBuilder());
    }

    @Test
    void generateScriptNormalizesSectionsAndAppliesFallbacks() {
        String providerJson = """
                {
                  "title": "  JWT Mistakes in Microservices  ",
                  "hook": "  This one JWT mistake silently breaks auth across services.  ",
                  "sections": [
                    {
                      "label": "Opening",
                      "spokenText": "This one JWT mistake silently breaks auth across services.",
                      "visualSuggestion": "Face cam with bold subtitle overlay"
                    },
                    {
                      "label": "",
                      "spokenText": "Make sure every downstream service checks both signature and issuer.",
                      "visualSuggestion": "   "
                    }
                  ],
                  "callToAction": "  Save this checklist before your next deployment. ",
                  "estimatedDurationSeconds": 28
                }
                """;
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(providerJson)))));

        GenerateScriptRequest request = new GenerateScriptRequest(
                "Microservice JWT validation",
                "This one JWT mistake silently breaks auth across services.",
                "Java Backend",
                "Spring developers",
                "Pragmatic",
                null,
                "YouTube Shorts",
                null
        );

        GenerateScriptResponse response = scriptGenerationService.generateScript(request);

        assertThat(response.title()).isEqualTo("JWT Mistakes in Microservices");
        assertThat(response.hook()).isEqualTo("This one JWT mistake silently breaks auth across services.");
        assertThat(response.sections()).hasSize(2);
        assertThat(response.sections().get(0).label()).isEqualTo("Opening");
        assertThat(response.sections().get(0).visualSuggestion()).isEqualTo("Face cam with bold subtitle overlay");
        assertThat(response.sections().get(1).label()).isEqualTo("Section 2");
        assertThat(response.sections().get(1).visualSuggestion()).isNull();
        assertThat(response.callToAction()).isEqualTo("Save this checklist before your next deployment.");
        assertThat(response.estimatedDurationSeconds()).isEqualTo(28);

        ArgumentCaptor<Prompt> promptCaptor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(promptCaptor.capture());
        String promptText = promptCaptor.getValue().getContents();
        assertThat(promptText).contains("YouTube Shorts");
        assertThat(promptText).contains("30 seconds");
    }

    @Test
    void generateScriptWrapsProviderFailureWithoutExposingDetails() {
        when(chatModel.call(any(Prompt.class)))
                .thenThrow(new RuntimeException("Gemini upstream error with API key AIzaSecretKey999"));

        GenerateScriptRequest request = new GenerateScriptRequest(
                "Docker multi-stage builds",
                "Your Spring Boot Docker image is probably 3x larger than it needs to be.",
                "DevOps",
                null,
                null,
                "English",
                "Instagram Reels",
                40
        );

        assertThatThrownBy(() -> scriptGenerationService.generateScript(request))
                .isInstanceOf(AiGenerationException.class)
                .hasMessage("Failed to generate script. Please try again later.")
                .hasMessageNotContaining("AIzaSecretKey999")
                .hasMessageNotContaining("Gemini");
    }

    @Test
    void generateScriptRejectsEmptySections() {
        String emptySectionsJson = """
                {
                  "title": "Sample Title",
                  "hook": "Sample Hook",
                  "sections": [],
                  "callToAction": "Follow for more",
                  "estimatedDurationSeconds": 30
                }
                """;
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(emptySectionsJson)))));

        GenerateScriptRequest request = new GenerateScriptRequest(
                "Testing Spring Security",
                "Stop skipping security tests.",
                "Java",
                null,
                null,
                "English",
                null,
                30
        );

        assertThatThrownBy(() -> scriptGenerationService.generateScript(request))
                .isInstanceOf(AiGenerationException.class)
                .hasMessage("Failed to generate script. Please try again later.");
    }
}
