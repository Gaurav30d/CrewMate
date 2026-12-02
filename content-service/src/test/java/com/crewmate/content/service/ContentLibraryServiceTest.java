package com.crewmate.content.service;

import com.crewmate.content.common.exception.ResourceNotFoundException;
import com.crewmate.content.dto.CreateLibraryItemRequest;
import com.crewmate.content.dto.LibraryItemResponse;
import com.crewmate.content.dto.PagedResponse;
import com.crewmate.content.dto.UpdateLibraryItemRequest;
import com.crewmate.content.entity.ContentLibraryItem;
import com.crewmate.content.entity.ContentType;
import com.crewmate.content.repository.ContentLibraryRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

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
    void listItemsClampsPageBoundsAndFiltersByContentType() {
        UUID userId = UUID.randomUUID();
        ContentLibraryItem item = buildItem(UUID.randomUUID(), userId, "Script 1", ContentType.SCRIPT, "Full script");

        when(contentLibraryRepository.findAllByUserIdAndContentType(eq(userId), eq(ContentType.SCRIPT), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(item)));

        PagedResponse<LibraryItemResponse> response = contentLibraryService.listItems(userId, ContentType.SCRIPT, -2, 500);

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(contentLibraryRepository).findAllByUserIdAndContentType(eq(userId), eq(ContentType.SCRIPT), pageableCaptor.capture());
        assertThat(pageableCaptor.getValue().getPageNumber()).isZero();
        assertThat(pageableCaptor.getValue().getPageSize()).isEqualTo(100);
        assertThat(response.content()).hasSize(1);
        assertThat(response.content().get(0).contentType()).isEqualTo(ContentType.SCRIPT);
    }

    @Test
    void updateItemUpdatesOnlyProvidedFields() {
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
