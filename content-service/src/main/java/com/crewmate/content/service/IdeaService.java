package com.crewmate.content.service;

import com.crewmate.content.common.exception.ResourceNotFoundException;
import com.crewmate.content.dto.IdeaRequest;
import com.crewmate.content.dto.IdeaResponse;
import com.crewmate.content.dto.PagedResponse;
import com.crewmate.content.entity.Idea;
import com.crewmate.content.entity.IdeaStatus;
import com.crewmate.content.repository.IdeaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Handles CRUD operations for creator ideas scoped strictly to the authenticated user.
 */
@Service
public class IdeaService {

    private static final int MAX_PAGE_SIZE = 100;

    private final IdeaRepository ideaRepository;

    public IdeaService(IdeaRepository ideaRepository) {
        this.ideaRepository = ideaRepository;
    }

    @Transactional
    public IdeaResponse createIdea(UUID userId, IdeaRequest request) {
        Idea idea = new Idea();
        idea.setUserId(userId);
        idea.setTitle(request.title());
        idea.setDescription(request.description());
        idea.setCategory(request.category());
        idea.setStatus(request.status() != null ? request.status() : IdeaStatus.IDEA);

        Idea saved = ideaRepository.saveAndFlush(idea);
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public PagedResponse<IdeaResponse> listIdeas(UUID userId, IdeaStatus status, int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt"));

        Page<Idea> ideasPage = status != null
                ? ideaRepository.findAllByUserIdAndStatus(userId, status, pageable)
                : ideaRepository.findAllByUserId(userId, pageable);

        return new PagedResponse<>(
                ideasPage.getContent().stream().map(this::toResponse).toList(),
                ideasPage.getNumber(),
                ideasPage.getSize(),
                ideasPage.getTotalElements(),
                ideasPage.getTotalPages(),
                ideasPage.isLast()
        );
    }

    @Transactional(readOnly = true)
    public IdeaResponse getIdea(UUID userId, UUID ideaId) {
        Idea idea = findOwnedIdea(userId, ideaId);
        return toResponse(idea);
    }

    @Transactional
    public IdeaResponse updateIdea(UUID userId, UUID ideaId, IdeaRequest request) {
        Idea idea = findOwnedIdea(userId, ideaId);
        idea.setTitle(request.title());
        idea.setDescription(request.description());
        idea.setCategory(request.category());
        if (request.status() != null) {
            idea.setStatus(request.status());
        }

        Idea updated = ideaRepository.saveAndFlush(idea);
        return toResponse(updated);
    }

    @Transactional
    public void deleteIdea(UUID userId, UUID ideaId) {
        Idea idea = findOwnedIdea(userId, ideaId);
        ideaRepository.delete(idea);
    }

    private Idea findOwnedIdea(UUID userId, UUID ideaId) {
        return ideaRepository.findByIdAndUserId(ideaId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Idea not found"));
    }

    private IdeaResponse toResponse(Idea idea) {
        return new IdeaResponse(
                idea.getId(),
                idea.getUserId(),
                idea.getTitle(),
                idea.getDescription(),
                idea.getCategory(),
                idea.getStatus(),
                idea.getCreatedAt(),
                idea.getUpdatedAt()
        );
    }
}
