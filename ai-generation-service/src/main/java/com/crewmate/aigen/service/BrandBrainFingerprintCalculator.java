package com.crewmate.aigen.service;

import com.crewmate.aigen.dto.CreatorProfileContextDto;
import com.crewmate.aigen.dto.YouTubeVideoAnalyticsItemDto;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;

/**
 * Computes unambiguous, deterministic SHA-256 content fingerprints for YouTube
 * Brand Brain analysis using length-prefixed canonical binary framing.
 *
 * <p>Only content-defining inputs (creator profile, selection options, and ordered
 * eligible video metadata) are hashed. Engagement/performance analytics and credentials
 * are intentionally excluded.
 */
@Component
public class BrandBrainFingerprintCalculator {

    private static final String VIDEO_HASH_DOMAIN = "CREWMATE_BRAND_BRAIN_VIDEO_V1";
    private static final String CHANNEL_HASH_DOMAIN = "CREWMATE_BRAND_BRAIN_CHANNEL_V1";
    private static final HexFormat HEX_LOWERCASE = HexFormat.of();

    /**
     * Computes a deterministic 64-character lowercase SHA-256 hex digest representing
     * the creator profile baseline, selection options, and ordered eligible videos.
     */
    public String computeChannelFingerprint(
            CreatorProfileContextDto creatorProfile,
            int maxVideos,
            boolean includeUnlisted,
            List<YouTubeVideoAnalyticsItemDto> eligibleVideos
    ) {
        try {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream(1024);
            DataOutputStream out = new DataOutputStream(buffer);

            writeRequiredText(out, CHANNEL_HASH_DOMAIN);
            writeCreatorProfile(out, creatorProfile);
            out.writeInt(maxVideos);
            out.writeBoolean(includeUnlisted);
            writeEligibleVideos(out, eligibleVideos);

            out.flush();
            return sha256Hex(buffer.toByteArray());
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to serialize Brand Brain fingerprint input", ex);
        }
    }

    /**
     * Computes a deterministic 64-character lowercase SHA-256 hex digest for a single
     * eligible YouTube video's content metadata.
     */
    public String computeVideoContentHash(YouTubeVideoAnalyticsItemDto video) {
        Objects.requireNonNull(video, "Video item is required");
        try {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream(256);
            DataOutputStream out = new DataOutputStream(buffer);

            writeRequiredText(out, VIDEO_HASH_DOMAIN);
            writeOptionalText(out, video.videoId());
            writeOptionalText(out, video.title());
            writeOptionalText(out, video.description());
            writeOptionalLong(out, video.durationSeconds());
            writeOptionalText(out, normalizeLowerText(video.privacyStatus()));
            writeOptionalText(out, video.publishedAt() != null ? video.publishedAt().toString() : null);

            out.flush();
            return sha256Hex(buffer.toByteArray());
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to serialize video content hash input", ex);
        }
    }

    private void writeCreatorProfile(DataOutputStream out, CreatorProfileContextDto profile) throws IOException {
        if (profile == null) {
            out.writeBoolean(false);
            return;
        }
        out.writeBoolean(true);
        writeOptionalText(out, profile.bio());
        writeOptionalText(out, profile.niche());
        writeOptionalText(out, profile.language());
        writeOptionalText(out, profile.targetAudience());

        List<String> normalizedPillars = profile.contentPillars() == null
                ? List.of()
                : profile.contentPillars().stream()
                        .map(BrandBrainFingerprintCalculator::normalizeOptionalText)
                        .filter(Objects::nonNull)
                        .toList();
        out.writeInt(normalizedPillars.size());
        for (String pillar : normalizedPillars) {
            writeRequiredText(out, pillar);
        }

        writeOptionalText(out, profile.brandVoice());
        writeOptionalText(out, profile.brandPreferences());
        writeOptionalText(out, profile.updatedAt() != null ? profile.updatedAt().toString() : null);
    }

    private void writeEligibleVideos(DataOutputStream out, List<YouTubeVideoAnalyticsItemDto> eligibleVideos)
            throws IOException {
        List<YouTubeVideoAnalyticsItemDto> nonNullVideos = eligibleVideos == null
                ? List.of()
                : eligibleVideos.stream().filter(Objects::nonNull).toList();

        out.writeInt(nonNullVideos.size());
        for (YouTubeVideoAnalyticsItemDto video : nonNullVideos) {
            writeRequiredText(out, computeVideoContentHash(video));
        }
    }

    private static void writeOptionalLong(DataOutputStream out, Long value) throws IOException {
        if (value == null) {
            out.writeBoolean(false);
        } else {
            out.writeBoolean(true);
            out.writeLong(value);
        }
    }

    private static void writeOptionalText(DataOutputStream out, String rawValue) throws IOException {
        String normalized = normalizeOptionalText(rawValue);
        if (normalized == null) {
            out.writeBoolean(false);
        } else {
            out.writeBoolean(true);
            writeRequiredText(out, normalized);
        }
    }

    private static void writeRequiredText(DataOutputStream out, String text) throws IOException {
        byte[] utf8 = text.getBytes(StandardCharsets.UTF_8);
        out.writeInt(utf8.length);
        out.write(utf8);
    }

    private static String normalizeOptionalText(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static String normalizeLowerText(String value) {
        String normalized = normalizeOptionalText(value);
        return normalized != null ? normalized.toLowerCase(java.util.Locale.ROOT) : null;
    }

    private static String sha256Hex(byte[] input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HEX_LOWERCASE.formatHex(digest.digest(input));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 MessageDigest algorithm is unavailable", ex);
        }
    }
}
