package com.crewmate.aigen.service;

import com.crewmate.aigen.common.exception.AiGenerationException;
import com.crewmate.aigen.dto.LibrarySourceItemDto;
import com.crewmate.aigen.dto.RepurposeContentRequest;
import com.crewmate.aigen.dto.RepurposeContentResponse;
import com.crewmate.aigen.dto.RepurposeTargetPlatform;
import com.crewmate.aigen.dto.SourceContentType;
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
import org.springframework.ai.converter.BeanOutputConverter;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RepurposeGenerationServiceTest {

    private ContentLibraryClient contentLibraryClient;
    private ChatModel chatModel;
    private RepurposeGenerationService repurposeGenerationService;

    @BeforeEach
    void setUp() {
        contentLibraryClient = mock(ContentLibraryClient.class);
        chatModel = mock(ChatModel.class);
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        ChatClient chatClient = ChatClient.create(chatModel);
        repurposeGenerationService = new RepurposeGenerationService(
                contentLibraryClient,
                chatClient,
                new RepurposePromptBuilder()
        );
    }

    @Test
    void generatesSinglePlatformInlineWithoutCallingContentServiceAndAppliesDefaults() {
        String providerJson = """
                {
                  "outputs": [
                    {
                      "platform": "LINKEDIN_POST",
                      "title": "  Kafka Outbox Tradeoffs  ",
                      "hook": "  Most distributed event bugs happen between DB commit and broker send.  ",
                      "sections": [
                        { "label": "Ignored", "spokenText": "Should be cleared", "visualSuggestion": null }
                      ],
                      "body": "  Persist your outbox event in the same database transaction as state updates.  ",
                      "caption": "Should be cleared",
                      "callToAction": "  How do you handle outbox retries?  ",
                      "hashtags": ["  #Kafka ", " ", "#SpringBoot  "],
                      "estimatedDurationSeconds": 45
                    }
                  ]
                }
                """;
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(providerJson)))));

        RepurposeContentRequest request = new RepurposeContentRequest(
                null,
                SourceContentType.IDEA,
                "  Kafka Outbox Basics  ",
                "  Always persist outbox records inside the local DB transaction.  ",
                List.of(RepurposeTargetPlatform.LINKEDIN_POST),
                null,
                null,
                null,
                "   ",
                "  Focus on simplicity  "
        );

        RepurposeContentResponse response = repurposeGenerationService.repurpose(request, "caller-jwt");

        assertThat(response.sourceLibraryItemId()).isNull();
        assertThat(response.sourceType()).isEqualTo(SourceContentType.IDEA);
        assertThat(response.sourceTitle()).isEqualTo("Kafka Outbox Basics");
        assertThat(response.language()).isEqualTo("English");
        assertThat(response.outputs()).hasSize(1);

        var output = response.outputs().get(0);
        assertThat(output.platform()).isEqualTo(RepurposeTargetPlatform.LINKEDIN_POST);
        assertThat(output.title()).isEqualTo("Kafka Outbox Tradeoffs");
        assertThat(output.hook()).isEqualTo("Most distributed event bugs happen between DB commit and broker send.");
        assertThat(output.sections()).isEmpty();
        assertThat(output.body()).isEqualTo("Persist your outbox event in the same database transaction as state updates.");
        assertThat(output.caption()).isNull();
        assertThat(output.callToAction()).isEqualTo("How do you handle outbox retries?");
        assertThat(output.hashtags()).containsExactly("#Kafka", "#SpringBoot");
        assertThat(output.estimatedDurationSeconds()).isNull();

        verifyNoInteractions(contentLibraryClient);

        ArgumentCaptor<Prompt> promptCaptor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(promptCaptor.capture());
        assertThat(promptCaptor.getValue().getContents())
                .contains("Always persist outbox records inside the local DB transaction.")
                .contains("LINKEDIN_POST");
    }

    @Test
    void generatesMultiPlatformFromLibraryItemPreservingExactRequestedOrder() {
        UUID itemId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        String jwt = "caller-jwt-token";

        when(contentLibraryClient.fetchLibraryItem(itemId, jwt)).thenReturn(new LibrarySourceItemDto(
                itemId,
                userId,
                "  Docker Build Tricks  ",
                "SCRIPT",
                "  Use multi-stage builds to shrink Spring Boot images.  ",
                Instant.now(),
                Instant.now()
        ));

        // Return platforms in reverse order of request to verify explicit ordering.
        String providerJson = """
                {
                  "outputs": [
                    {
                      "platform": "INSTAGRAM_CAPTION",
                      "title": null,
                      "hook": "Your Spring Boot container doesn't need the JDK at runtime.",
                      "sections": [],
                      "body": "Use a multi-stage Dockerfile so only the runtime JRE ships in production.",
                      "caption": null,
                      "callToAction": "Save this before your next Docker build.",
                      "hashtags": null,
                      "estimatedDurationSeconds": null
                    },
                    {
                      "platform": "LINKEDIN_POST",
                      "title": null,
                      "hook": "Why are your Spring Boot Docker images still 800MB?",
                      "sections": [],
                      "body": "Separating build and runtime stages keeps deployments faster and smaller.",
                      "caption": null,
                      "callToAction": "What base image are you running today?",
                      "hashtags": ["#Docker", "#Java", "#SpringBoot"],
                      "estimatedDurationSeconds": null
                    },
                    {
                      "platform": "YOUTUBE_SHORT",
                      "title": "Shrink Spring Boot Docker Images",
                      "hook": "Stop shipping Maven inside your production container.",
                      "sections": [
                        {
                          "label": "Hook",
                          "spokenText": "Stop shipping Maven inside your production container.",
                          "visualSuggestion": "Split screen Dockerfile comparison"
                        },
                        {
                          "label": "",
                          "spokenText": "Compile in stage one and copy the fat jar into an Alpine JRE image.",
                          "visualSuggestion": "  "
                        }
                      ],
                      "body": "Should be nulled",
                      "caption": "Multi-stage Docker builds in 30 seconds.",
                      "callToAction": "Subscribe for more Spring Boot tips.",
                      "hashtags": ["#Shorts", "#Java"],
                      "estimatedDurationSeconds": 30
                    },
                    {
                      "platform": "INSTAGRAM_REEL",
                      "title": "  Multi-Stage Docker Builds  ",
                      "hook": "Cut your container size cleanly with two FROM lines.",
                      "sections": [
                        {
                          "label": "Opening",
                          "spokenText": "Cut your container size cleanly with two FROM lines.",
                          "visualSuggestion": "On-screen text: Two FROM stages"
                        }
                      ],
                      "body": null,
                      "caption": "Keep build tools out of production containers.",
                      "callToAction": "Comment DOCKER for the template.",
                      "hashtags": ["#DevOps", "#Backend"],
                      "estimatedDurationSeconds": 25
                    }
                  ]
                }
                """;
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(providerJson)))));

        RepurposeContentRequest request = new RepurposeContentRequest(
                itemId,
                null,
                null,
                null,
                List.of(
                        RepurposeTargetPlatform.INSTAGRAM_REEL,
                        RepurposeTargetPlatform.YOUTUBE_SHORT,
                        RepurposeTargetPlatform.LINKEDIN_POST,
                        RepurposeTargetPlatform.INSTAGRAM_CAPTION
                ),
                "DevOps",
                "Java engineers",
                "Practical",
                null,
                null
        );

        RepurposeContentResponse response = repurposeGenerationService.repurpose(request, jwt);

        assertThat(response.sourceLibraryItemId()).isEqualTo(itemId);
        assertThat(response.sourceType()).isEqualTo(SourceContentType.SCRIPT);
        assertThat(response.sourceTitle()).isEqualTo("Docker Build Tricks");
        assertThat(response.language()).isEqualTo("English");
        assertThat(response.outputs())
                .extracting(output -> output.platform())
                .containsExactly(
                        RepurposeTargetPlatform.INSTAGRAM_REEL,
                        RepurposeTargetPlatform.YOUTUBE_SHORT,
                        RepurposeTargetPlatform.LINKEDIN_POST,
                        RepurposeTargetPlatform.INSTAGRAM_CAPTION
                );

        var ytShort = response.outputs().get(1);
        assertThat(ytShort.title()).isEqualTo("Shrink Spring Boot Docker Images");
        assertThat(ytShort.hook()).isEqualTo("Stop shipping Maven inside your production container.");
        assertThat(ytShort.body()).isNull();
        assertThat(ytShort.caption()).isEqualTo("Multi-stage Docker builds in 30 seconds.");
        assertThat(ytShort.callToAction()).isEqualTo("Subscribe for more Spring Boot tips.");
        assertThat(ytShort.hashtags()).containsExactly("#Shorts", "#Java");
        assertThat(ytShort.sections()).hasSize(2);
        assertThat(ytShort.sections().get(1).label()).isEqualTo("Section 2");
        assertThat(ytShort.sections().get(1).visualSuggestion()).isNull();
        assertThat(ytShort.estimatedDurationSeconds()).isEqualTo(30);

        var igReel = response.outputs().get(0);
        assertThat(igReel.title()).isEqualTo("Multi-Stage Docker Builds");
        assertThat(igReel.hook()).isEqualTo("Cut your container size cleanly with two FROM lines.");
        assertThat(igReel.body()).isNull();
        assertThat(igReel.caption()).isEqualTo("Keep build tools out of production containers.");
        assertThat(igReel.callToAction()).isEqualTo("Comment DOCKER for the template.");
        assertThat(igReel.hashtags()).containsExactly("#DevOps", "#Backend");
        assertThat(igReel.sections()).hasSize(1);
        assertThat(igReel.estimatedDurationSeconds()).isEqualTo(25);

        var igCaption = response.outputs().get(3);
        assertThat(igCaption.hashtags()).isEmpty();
        assertThat(igCaption.sections()).isEmpty();
        assertThat(igCaption.estimatedDurationSeconds()).isNull();

        verify(contentLibraryClient).fetchLibraryItem(itemId, jwt);
    }

    @Test
    void rejectsMissingDuplicateAndUnrequestedPlatformOutputs() {
        RepurposeContentRequest twoPlatforms = inlineRequest(
                List.of(RepurposeTargetPlatform.YOUTUBE_SHORT, RepurposeTargetPlatform.LINKEDIN_POST)
        );

        // Missing LINKEDIN_POST
        mockProviderResponse("""
                {
                  "outputs": [
                    {
                      "platform": "YOUTUBE_SHORT",
                      "title": "Short Title",
                      "hook": "Hook text",
                      "sections": [{ "label": "Opening", "spokenText": "Line", "visualSuggestion": "Shot" }],
                      "callToAction": "Follow",
                      "hashtags": [],
                      "estimatedDurationSeconds": 25
                    }
                  ]
                }
                """);
        assertThatThrownBy(() -> repurposeGenerationService.repurpose(twoPlatforms, "jwt"))
                .isInstanceOf(AiGenerationException.class)
                .hasMessage("Failed to repurpose content. Please try again later.");

        // Duplicate LINKEDIN_POST
        RepurposeContentRequest singleLinkedIn = inlineRequest(List.of(RepurposeTargetPlatform.LINKEDIN_POST));
        mockProviderResponse("""
                {
                  "outputs": [
                    {
                      "platform": "LINKEDIN_POST",
                      "hook": "Hook 1",
                      "sections": [],
                      "body": "Body 1",
                      "callToAction": "CTA 1",
                      "hashtags": []
                    },
                    {
                      "platform": "LINKEDIN_POST",
                      "hook": "Hook 2",
                      "sections": [],
                      "body": "Body 2",
                      "callToAction": "CTA 2",
                      "hashtags": []
                    }
                  ]
                }
                """);
        assertThatThrownBy(() -> repurposeGenerationService.repurpose(singleLinkedIn, "jwt"))
                .isInstanceOf(AiGenerationException.class)
                .hasMessage("Failed to repurpose content. Please try again later.");

        // Unrequested platform returned
        mockProviderResponse("""
                {
                  "outputs": [
                    {
                      "platform": "INSTAGRAM_CAPTION",
                      "hook": "Hook 1",
                      "sections": [],
                      "body": "Body 1",
                      "callToAction": "CTA 1",
                      "hashtags": []
                    }
                  ]
                }
                """);
        assertThatThrownBy(() -> repurposeGenerationService.repurpose(singleLinkedIn, "jwt"))
                .isInstanceOf(AiGenerationException.class)
                .hasMessage("Failed to repurpose content. Please try again later.");
    }

    @Test
    void rejectsEmptySectionsInvalidDurationEmptyBodiesAndMissingRequiredFields() {
        // Empty sections on INSTAGRAM_REEL
        mockProviderResponse("""
                {
                  "outputs": [
                    {
                      "platform": "INSTAGRAM_REEL",
                      "title": "Reel Title",
                      "hook": "Strong hook",
                      "sections": [],
                      "caption": "Caption",
                      "callToAction": "Follow",
                      "hashtags": [],
                      "estimatedDurationSeconds": 25
                    }
                  ]
                }
                """);
        assertThatThrownBy(() -> repurposeGenerationService.repurpose(
                inlineRequest(List.of(RepurposeTargetPlatform.INSTAGRAM_REEL)), "jwt"))
                .isInstanceOf(AiGenerationException.class);

        // Zero duration on YOUTUBE_SHORT
        mockProviderResponse("""
                {
                  "outputs": [
                    {
                      "platform": "YOUTUBE_SHORT",
                      "title": "Short Title",
                      "hook": "Strong hook",
                      "sections": [{ "label": "Opening", "spokenText": "Spoken line", "visualSuggestion": "Text" }],
                      "caption": "Caption",
                      "callToAction": "Subscribe",
                      "hashtags": [],
                      "estimatedDurationSeconds": 0
                    }
                  ]
                }
                """);
        assertThatThrownBy(() -> repurposeGenerationService.repurpose(
                inlineRequest(List.of(RepurposeTargetPlatform.YOUTUBE_SHORT)), "jwt"))
                .isInstanceOf(AiGenerationException.class);

        // Null or blank title on INSTAGRAM_REEL
        mockProviderResponse("""
                {
                  "outputs": [
                    {
                      "platform": "INSTAGRAM_REEL",
                      "title": null,
                      "hook": "Strong hook",
                      "sections": [{ "label": "Opening", "spokenText": "Spoken line", "visualSuggestion": "Text" }],
                      "caption": "Caption",
                      "callToAction": "Follow",
                      "hashtags": ["#Reels"],
                      "estimatedDurationSeconds": 25
                    }
                  ]
                }
                """);
        assertThatThrownBy(() -> repurposeGenerationService.repurpose(
                inlineRequest(List.of(RepurposeTargetPlatform.INSTAGRAM_REEL)), "jwt"))
                .isInstanceOf(AiGenerationException.class)
                .hasMessage("Failed to repurpose content. Please try again later.");

        // Missing title on YOUTUBE_SHORT
        mockProviderResponse("""
                {
                  "outputs": [
                    {
                      "platform": "YOUTUBE_SHORT",
                      "title": "   ",
                      "hook": "Strong hook",
                      "sections": [{ "label": "Opening", "spokenText": "Spoken line", "visualSuggestion": "Text" }],
                      "caption": "Caption",
                      "callToAction": "Subscribe",
                      "hashtags": [],
                      "estimatedDurationSeconds": 30
                    }
                  ]
                }
                """);
        assertThatThrownBy(() -> repurposeGenerationService.repurpose(
                inlineRequest(List.of(RepurposeTargetPlatform.YOUTUBE_SHORT)), "jwt"))
                .isInstanceOf(AiGenerationException.class)
                .hasMessage("Failed to repurpose content. Please try again later.");

        // Blank body on LINKEDIN_POST
        mockProviderResponse("""
                {
                  "outputs": [
                    {
                      "platform": "LINKEDIN_POST",
                      "hook": "Opening line",
                      "sections": [],
                      "body": "   ",
                      "callToAction": "Share thoughts",
                      "hashtags": []
                    }
                  ]
                }
                """);
        assertThatThrownBy(() -> repurposeGenerationService.repurpose(
                inlineRequest(List.of(RepurposeTargetPlatform.LINKEDIN_POST)), "jwt"))
                .isInstanceOf(AiGenerationException.class);

        // Null body on INSTAGRAM_CAPTION
        mockProviderResponse("""
                {
                  "outputs": [
                    {
                      "platform": "INSTAGRAM_CAPTION",
                      "hook": "Opening line",
                      "sections": [],
                      "body": null,
                      "callToAction": "Save this post",
                      "hashtags": []
                    }
                  ]
                }
                """);
        assertThatThrownBy(() -> repurposeGenerationService.repurpose(
                inlineRequest(List.of(RepurposeTargetPlatform.INSTAGRAM_CAPTION)), "jwt"))
                .isInstanceOf(AiGenerationException.class);

        // Missing hook and CTA on INSTAGRAM_CAPTION
        mockProviderResponse("""
                {
                  "outputs": [
                    {
                      "platform": "INSTAGRAM_CAPTION",
                      "hook": "",
                      "sections": [],
                      "body": "Helpful summary",
                      "callToAction": "   ",
                      "hashtags": []
                    }
                  ]
                }
                """);
        assertThatThrownBy(() -> repurposeGenerationService.repurpose(
                inlineRequest(List.of(RepurposeTargetPlatform.INSTAGRAM_CAPTION)), "jwt"))
                .isInstanceOf(AiGenerationException.class);
    }

    @Test
    void wrapsProviderFailureAndMalformedJsonWithoutLeakingSensitiveDetails() {
        RepurposeContentRequest request = inlineRequest(List.of(RepurposeTargetPlatform.LINKEDIN_POST));

        // Provider RuntimeException leaking simulated API key
        when(chatModel.call(any(Prompt.class)))
                .thenThrow(new RuntimeException("Gemini upstream error with key AIzaSecretLeak777"));

        assertThatThrownBy(() -> repurposeGenerationService.repurpose(request, "jwt"))
                .isInstanceOf(AiGenerationException.class)
                .hasMessage("Failed to repurpose content. Please try again later.")
                .hasMessageNotContaining("AIzaSecretLeak777")
                .hasMessageNotContaining("Gemini");

        // Malformed non-JSON output from model
        mockProviderResponse("not valid json { broken");

        assertThatThrownBy(() -> repurposeGenerationService.repurpose(request, "jwt"))
                .isInstanceOf(AiGenerationException.class)
                .hasMessage("Failed to repurpose content. Please try again later.");
    }

    @Test
    void structuredOutputSchemaMarksTitleAndCoreFieldsAsRequired() {
        BeanOutputConverter<RepurposeGenerationService.GeneratedRepurposePayload> converter =
                new BeanOutputConverter<>(RepurposeGenerationService.GeneratedRepurposePayload.class);
        String schema = converter.getJsonSchema();

        assertThat(schema).contains("\"required\"");
        assertThat(schema).contains("\"title\"");
        assertThat(schema).contains("\"hook\"");
        assertThat(schema).contains("\"sections\"");
        assertThat(schema).contains("\"callToAction\"");
        assertThat(schema).contains("must never be null or blank for INSTAGRAM_REEL or YOUTUBE_SHORT");
    }

    private void mockProviderResponse(String content) {
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(content)))));
    }

    private RepurposeContentRequest inlineRequest(List<RepurposeTargetPlatform> platforms) {
        return new RepurposeContentRequest(
                null,
                SourceContentType.SCRIPT,
                "Source Title",
                "Validate JWT signature, expiration, and issuer on every service.",
                platforms,
                "Java Backend",
                "Backend developers",
                null,
                "English",
                null
        );
    }
}
