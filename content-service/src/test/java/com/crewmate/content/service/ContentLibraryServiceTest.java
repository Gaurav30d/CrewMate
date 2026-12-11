package com.crewmate.content.service;

import com.crewmate.content.common.exception.ResourceNotFoundException;
import com.crewmate.content.dto.CreateLibraryItemRequest;
import com.crewmate.content.dto.LibraryItemResponse;
import com.crewmate.content.dto.PagedResponse;
import com.crewmate.content.dto.RepurposedLibraryItemResponse;
import com.crewmate.content.dto.RepurposedScriptSectionDto;
import com.crewmate.content.dto.SaveRepurposedDraftRequest;
import com.crewmate.content.dto.SaveRepurposedDraftsBatchRequest;
import com.crewmate.content.dto.SaveRepurposedDraftsBatchResponse;
import com.crewmate.content.dto.UpdateLibraryItemRequest;
import com.crewmate.content.dto.UpdateRepurposedDraftRequest;
import com.crewmate.content.entity.ContentLibraryItem;
import com.crewmate.content.entity.ContentType;
import com.crewmate.content.entity.RepurposedPlatform;
import com.crewmate.content.entity.RepurposedSourceType;
import com.crewmate.content.repository.ContentLibraryRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ContentLibraryServiceTest {

    @Mock
    private ContentLibraryRepository contentLibraryRepository;

    @InjectMocks
    private ContentLibraryService contentLibraryService;

    @Test
    void saveItemPersistsOwnedContentAndMapsResponse() {
        UUID userId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        Instant now = Instant.now();

        when(contentLibraryRepository.saveAndFlush(any(ContentLibraryItem.class))).thenAnswer(invocation -> {
            ContentLibraryItem entity = invocation.getArgument(0);
            entity.setId(itemId);
            entity.setCreatedAt(now);
            entity.setUpdatedAt(now);
            return entity;
        });

        CreateLibraryItemRequest request = new CreateLibraryItemRequest(
                "  My Viral Hook  ",
                ContentType.HOOK,
                "  Stop doing this in Spring Boot!  "
        );

        LibraryItemResponse response = contentLibraryService.saveItem(userId, request);

        assertThat(response.id()).isEqualTo(itemId);
        assertThat(response.userId()).isEqualTo(userId);
        assertThat(response.title()).isEqualTo("My Viral Hook");
        assertThat(response.contentType()).isEqualTo(ContentType.HOOK);
        assertThat(response.content()).isEqualTo("Stop doing this in Spring Boot!");
    }

    @Test
    void listItemsDefaultsToHookAndScriptWhenContentTypeIsNull() {
        UUID userId = UUID.randomUUID();
        ContentLibraryItem item = buildItem(UUID.randomUUID(), userId, "Script 1", ContentType.SCRIPT, "Full script");

        when(contentLibraryRepository.findAllByUserIdAndContentTypeIn(
                eq(userId),
                eq(List.of(ContentType.HOOK, ContentType.SCRIPT)),
                any(Pageable.class)
        )).thenReturn(new PageImpl<>(List.of(item)));

        PagedResponse<LibraryItemResponse> defaultList = contentLibraryService.listItems(userId, null, 0, 20);
        assertThat(defaultList.content()).hasSize(1);

        when(contentLibraryRepository.findAllByUserIdAndContentType(eq(userId), eq(ContentType.SCRIPT), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(item)));

        PagedResponse<LibraryItemResponse> filtered = contentLibraryService.listItems(userId, ContentType.SCRIPT, -2, 500);

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(contentLibraryRepository).findAllByUserIdAndContentType(eq(userId), eq(ContentType.SCRIPT), pageableCaptor.capture());
        assertThat(pageableCaptor.getValue().getPageNumber()).isZero();
        assertThat(pageableCaptor.getValue().getPageSize()).isEqualTo(100);
        assertThat(filtered.content()).hasSize(1);
        assertThat(filtered.content().get(0).contentType()).isEqualTo(ContentType.SCRIPT);
    }

    @Test
    void updateItemUpdatesOnlyProvidedFieldsAndRejectsRepurposedItems() {
        UUID userId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        ContentLibraryItem existing = buildItem(itemId, userId, "Old Title", ContentType.SCRIPT, "Original body");

        when(contentLibraryRepository.findByIdAndUserId(itemId, userId)).thenReturn(Optional.of(existing));
        when(contentLibraryRepository.saveAndFlush(existing)).thenReturn(existing);

        LibraryItemResponse updated = contentLibraryService.updateItem(
                userId,
                itemId,
                new UpdateLibraryItemRequest("New Title", null)
        );

        assertThat(updated.title()).isEqualTo("New Title");
        assertThat(updated.content()).isEqualTo("Original body");

        UUID repurposedId = UUID.randomUUID();
        ContentLibraryItem repurposed = buildItem(repurposedId, userId, "Reel", ContentType.REPURPOSED, "Synced");
        when(contentLibraryRepository.findByIdAndUserId(repurposedId, userId)).thenReturn(Optional.of(repurposed));

        assertThatThrownBy(() -> contentLibraryService.updateItem(
                userId,
                repurposedId,
                new UpdateLibraryItemRequest("Hijack", null)
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("/api/library/repurposed/{id}");
    }

    @Test
    void getAndDeleteThrowNotFoundWhenItemNotOwnedOrMissing() {
        UUID userId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        when(contentLibraryRepository.findByIdAndUserId(itemId, userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> contentLibraryService.getItem(userId, itemId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Content item not found");

        assertThatThrownBy(() -> contentLibraryService.deleteItem(userId, itemId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Content item not found");
    }

    @Test
    void saveRepurposedDraftValidatesSourceOwnershipAndSynchronizesReadableContent() {
        UUID userId = UUID.randomUUID();
        UUID sourceId = UUID.randomUUID();
        UUID newDraftId = UUID.randomUUID();
        Instant now = Instant.now();

        ContentLibraryItem sourceItem = buildItem(sourceId, userId, "Original Script", ContentType.SCRIPT, "Original content");
        when(contentLibraryRepository.findByIdAndUserId(sourceId, userId)).thenReturn(Optional.of(sourceItem));
        when(contentLibraryRepository.saveAndFlush(any(ContentLibraryItem.class))).thenAnswer(invocation -> {
            ContentLibraryItem entity = invocation.getArgument(0);
            entity.setId(newDraftId);
            entity.setCreatedAt(now);
            entity.setUpdatedAt(now);
            return entity;
        });

        SaveRepurposedDraftRequest request = new SaveRepurposedDraftRequest(
                RepurposedPlatform.INSTAGRAM_REEL,
                sourceId,
                RepurposedSourceType.SCRIPT,
                "JWT Issuer Pitfalls",
                "Checking the signature isn't enough.",
                List.of(new RepurposedScriptSectionDto("Opening", "Always validate iss too.", "Bold caption")),
                "Should be ignored for video",
                "Validate signature, exp, and iss.",
                "Comment JWT for more.",
                List.of("#Java", "#SpringBoot"),
                30
        );

        RepurposedLibraryItemResponse saved = contentLibraryService.saveRepurposedDraft(userId, request);

        assertThat(saved.id()).isEqualTo(newDraftId);
        assertThat(saved.id()).isNotEqualTo(sourceId);
        assertThat(saved.contentType()).isEqualTo(ContentType.REPURPOSED);
        assertThat(saved.platform()).isEqualTo(RepurposedPlatform.INSTAGRAM_REEL);
        assertThat(saved.sourceLibraryItemId()).isEqualTo(sourceId);
        assertThat(saved.sourceType()).isEqualTo(RepurposedSourceType.SCRIPT);
        assertThat(saved.body()).isNull();
        assertThat(saved.sections()).hasSize(1);
        assertThat(saved.hashtags()).containsExactly("#Java", "#SpringBoot");
        assertThat(saved.content())
                .contains("Checking the signature isn't enough.")
                .contains("[Opening]")
                .contains("Always validate iss too.")
                .contains("Visual: Bold caption")
                .contains("Comment JWT for more.")
                .contains("#Java #SpringBoot");

        // Original source item remains untouched
        assertThat(sourceItem.getTitle()).isEqualTo("Original Script");
        assertThat(sourceItem.getContent()).isEqualTo("Original content");
        assertThat(sourceItem.getContentType()).isEqualTo(ContentType.SCRIPT);
    }

    @Test
    void saveRepurposedDraftsBatchPersistsMultipleAndRejectsForeignSource() {
        UUID userId = UUID.randomUUID();
        UUID ownedSourceId = UUID.randomUUID();
        UUID foreignSourceId = UUID.randomUUID();
        ContentLibraryItem ownedSource = buildItem(ownedSourceId, userId, "Source", ContentType.HOOK, "Hook text");

        when(contentLibraryRepository.findByIdAndUserId(ownedSourceId, userId)).thenReturn(Optional.of(ownedSource));
        when(contentLibraryRepository.findByIdAndUserId(foreignSourceId, userId)).thenReturn(Optional.empty());
        when(contentLibraryRepository.saveAndFlush(any(ContentLibraryItem.class))).thenAnswer(invocation -> {
            ContentLibraryItem entity = invocation.getArgument(0);
            entity.setId(UUID.randomUUID());
            entity.setCreatedAt(Instant.now());
            entity.setUpdatedAt(Instant.now());
            return entity;
        });

        SaveRepurposedDraftRequest videoDraft = new SaveRepurposedDraftRequest(
                RepurposedPlatform.YOUTUBE_SHORT,
                ownedSourceId,
                RepurposedSourceType.HOOK,
                "Short Title",
                "Hook line",
                List.of(new RepurposedScriptSectionDto("Hook", "Spoken text", null)),
                null,
                "Caption",
                "Subscribe",
                List.of("#Shorts"),
                25
        );
        SaveRepurposedDraftRequest writtenDraft = new SaveRepurposedDraftRequest(
                RepurposedPlatform.LINKEDIN_POST,
                null,
                RepurposedSourceType.HOOK,
                "LinkedIn Post Title",
                "Opening line",
                List.of(new RepurposedScriptSectionDto("Ignored", "Should be cleared", null)),
                "Structured written post body.",
                "Ignored caption",
                "What do you think?",
                List.of("#Backend"),
                40
        );

        SaveRepurposedDraftsBatchResponse batchResponse = contentLibraryService.saveRepurposedDraftsBatch(
                userId,
                new SaveRepurposedDraftsBatchRequest(List.of(videoDraft, writtenDraft))
        );
        assertThat(batchResponse.items()).hasSize(2);
        assertThat(batchResponse.items().get(1).sections()).isEmpty();
        assertThat(batchResponse.items().get(1).caption()).isNull();
        assertThat(batchResponse.items().get(1).estimatedDurationSeconds()).isNull();
        assertThat(batchResponse.items().get(1).body()).isEqualTo("Structured written post body.");

        SaveRepurposedDraftRequest foreignDraft = new SaveRepurposedDraftRequest(
                RepurposedPlatform.INSTAGRAM_CAPTION,
                foreignSourceId,
                RepurposedSourceType.HOOK,
                "Foreign Draft",
                "Hook",
                null,
                "Body",
                null,
                "CTA",
                null,
                null
        );
        assertThatThrownBy(() -> contentLibraryService.saveRepurposedDraftsBatch(
                userId,
                new SaveRepurposedDraftsBatchRequest(List.of(videoDraft, foreignDraft))
        ))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Referenced source content item not found");
    }

    @Test
    @SuppressWarnings("unchecked")
    void updateListGetAndDeleteRepurposedDraftPreserveMetadataAndEnforcePlatformRules() {
        UUID userId = UUID.randomUUID();
        UUID draftId = UUID.randomUUID();
        UUID sourceId = UUID.randomUUID();

        ContentLibraryItem storedVideo = buildItem(draftId, userId, "Old Short", ContentType.REPURPOSED, "Old content");
        storedVideo.setPlatform(RepurposedPlatform.YOUTUBE_SHORT);
        storedVideo.setSourceLibraryItemId(sourceId);
        storedVideo.setSourceType(RepurposedSourceType.SCRIPT);
        storedVideo.setHook("Old hook");
        storedVideo.setCallToAction("Old CTA");
        storedVideo.setEstimatedDurationSeconds(30);
        storedVideo.setSectionsJson("[{\"label\":\"Opening\",\"spokenText\":\"Old line\"}]");
        storedVideo.setHashtagsJson("[\"#Old\"]");

        when(contentLibraryRepository.findByIdAndUserIdAndContentType(draftId, userId, ContentType.REPURPOSED))
                .thenReturn(Optional.of(storedVideo));
        when(contentLibraryRepository.saveAndFlush(storedVideo)).thenReturn(storedVideo);

        // Missing sections for video platform rejected cleanly
        UpdateRepurposedDraftRequest invalidVideoUpdate = new UpdateRepurposedDraftRequest(
                "Updated Short",
                "New hook",
                List.of(),
                null,
                "New caption",
                "New CTA",
                List.of("#Java"),
                35
        );
        assertThatThrownBy(() -> contentLibraryService.updateRepurposedDraft(userId, draftId, invalidVideoUpdate))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at least one script section");

        UpdateRepurposedDraftRequest validVideoUpdate = new UpdateRepurposedDraftRequest(
                "Updated Short",
                "New hook",
                List.of(new RepurposedScriptSectionDto("Opening", "Updated spoken text", "Screen grab")),
                null,
                "Updated caption",
                "New CTA",
                List.of("#Java", "#Shorts"),
                40
        );
        RepurposedLibraryItemResponse updated = contentLibraryService.updateRepurposedDraft(userId, draftId, validVideoUpdate);
        assertThat(updated.platform()).isEqualTo(RepurposedPlatform.YOUTUBE_SHORT);
        assertThat(updated.sourceLibraryItemId()).isEqualTo(sourceId);
        assertThat(updated.sourceType()).isEqualTo(RepurposedSourceType.SCRIPT);
        assertThat(updated.title()).isEqualTo("Updated Short");
        assertThat(updated.content()).contains("New hook").contains("Updated spoken text").contains("New CTA");

        when(contentLibraryRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(storedVideo)));
        PagedResponse<RepurposedLibraryItemResponse> listed = contentLibraryService.listRepurposedDrafts(
                userId, RepurposedPlatform.YOUTUBE_SHORT, sourceId, 0, 20
        );
        assertThat(listed.content()).hasSize(1);
        assertThat(contentLibraryService.getRepurposedDraft(userId, draftId).title()).isEqualTo("Updated Short");

        contentLibraryService.deleteRepurposedDraft(userId, draftId);
        verify(contentLibraryRepository).delete(storedVideo);
    }

    private ContentLibraryItem buildItem(UUID id, UUID userId, String title, ContentType type, String content) {
        ContentLibraryItem item = new ContentLibraryItem();
        item.setId(id);
        item.setUserId(userId);
        item.setTitle(title);
        item.setContentType(type);
        item.setContent(content);
        item.setCreatedAt(Instant.now());
        item.setUpdatedAt(Instant.now());
        return item;
    }
}
