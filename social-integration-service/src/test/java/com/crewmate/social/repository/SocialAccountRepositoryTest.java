package com.crewmate.social.repository;

import com.crewmate.social.crypto.TokenEncryptionService;
import com.crewmate.social.entity.SocialAccount;
import com.crewmate.social.entity.SocialConnectionStatus;
import com.crewmate.social.entity.SocialPlatform;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class SocialAccountRepositoryTest {

    @Autowired
    private SocialAccountRepository socialAccountRepository;

    @Autowired
    private TokenEncryptionService tokenEncryptionService;

    @BeforeEach
    void setUp() {
        socialAccountRepository.deleteAll();
    }

    @Test
    void persistsEncryptedSocialAccountAndScopesQueriesToOwner() {
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();
        String rawAccessToken = "ya29.raw-access-token";
        String rawRefreshToken = "1//raw-refresh-token";

        SocialAccount account = buildYouTubeAccount(
                userA,
                "UC_CHANNEL_1",
                "Creator Studio Channel",
                rawAccessToken,
                rawRefreshToken
        );

        SocialAccount saved = socialAccountRepository.saveAndFlush(account);

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getStatus()).isEqualTo(SocialConnectionStatus.ACTIVE);
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getUpdatedAt()).isNotNull();
        assertThat(saved.getEncryptedAccessToken()).isNotEqualTo(rawAccessToken);
        assertThat(saved.getEncryptedRefreshToken()).isNotEqualTo(rawRefreshToken);
        assertThat(tokenEncryptionService.decrypt(saved.getEncryptedAccessToken())).isEqualTo(rawAccessToken);
        assertThat(tokenEncryptionService.decrypt(saved.getEncryptedRefreshToken())).isEqualTo(rawRefreshToken);

        SocialAccount secondUserAccount = buildYouTubeAccount(
                userB,
                "UC_CHANNEL_B",
                "User B Channel",
                "ya29.other-access",
                null
        );
        socialAccountRepository.saveAndFlush(secondUserAccount);

        List<SocialAccount> userAAccounts = socialAccountRepository.findAllByUserIdOrderByCreatedAtDesc(userA);
        assertThat(userAAccounts).hasSize(1);
        assertThat(userAAccounts.get(0).getExternalAccountId()).isEqualTo("UC_CHANNEL_1");

        assertThat(socialAccountRepository.findAllByUserIdAndPlatformOrderByCreatedAtDesc(userA, SocialPlatform.YOUTUBE))
                .hasSize(1);
        assertThat(socialAccountRepository.findByIdAndUserId(saved.getId(), userA)).isPresent();
        assertThat(socialAccountRepository.findByIdAndUserId(saved.getId(), userB)).isEmpty();
        assertThat(socialAccountRepository.existsByUserIdAndPlatformAndExternalAccountId(
                userA, SocialPlatform.YOUTUBE, "UC_CHANNEL_1"
        )).isTrue();
        assertThat(socialAccountRepository.findByUserIdAndPlatformAndExternalAccountId(
                userB, SocialPlatform.YOUTUBE, "UC_CHANNEL_1"
        )).isEmpty();
    }

    @Test
    void enforcesUniqueConstraintPerUserWhileAllowingSameChannelAcrossDifferentUsers() {
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();
        String sharedChannelId = "UC_SHARED_CHANNEL";

        SocialAccount userAChannel = buildYouTubeAccount(
                userA, sharedChannelId, "Shared Channel", "ya29.token-a", "1//refresh-a"
        );
        SocialAccount userBChannel = buildYouTubeAccount(
                userB, sharedChannelId, "Shared Channel", "ya29.token-b", "1//refresh-b"
        );

        socialAccountRepository.saveAndFlush(userAChannel);
        SocialAccount savedUserB = socialAccountRepository.saveAndFlush(userBChannel);
        assertThat(savedUserB.getId()).isNotNull();

        SocialAccount duplicateUserAChannel = buildYouTubeAccount(
                userA, sharedChannelId, "Shared Channel Duplicate", "ya29.token-a2", "1//refresh-a2"
        );
        assertThatThrownBy(() -> socialAccountRepository.saveAndFlush(duplicateUserAChannel))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @Transactional
    void deleteByIdAndUserIdDoesNotDeleteAnotherUsersAccount() {
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();

        SocialAccount userAAccount = socialAccountRepository.saveAndFlush(
                buildYouTubeAccount(userA, "UC_A1", "Channel A1", "ya29.token-a", null)
        );

        long deletedByWrongUser = socialAccountRepository.deleteByIdAndUserId(userAAccount.getId(), userB);
        assertThat(deletedByWrongUser).isZero();
        assertThat(socialAccountRepository.findByIdAndUserId(userAAccount.getId(), userA)).isPresent();

        long deletedByOwner = socialAccountRepository.deleteByIdAndUserId(userAAccount.getId(), userA);
        assertThat(deletedByOwner).isEqualTo(1);
        assertThat(socialAccountRepository.findByIdAndUserId(userAAccount.getId(), userA)).isEmpty();
    }

    private SocialAccount buildYouTubeAccount(
            UUID userId,
            String externalAccountId,
            String accountName,
            String rawAccessToken,
            String rawRefreshToken
    ) {
        SocialAccount account = new SocialAccount();
        account.setUserId(userId);
        account.setPlatform(SocialPlatform.YOUTUBE);
        account.setExternalAccountId(externalAccountId);
        account.setExternalAccountName(accountName);
        account.setExternalAccountUrl("https://www.youtube.com/channel/" + externalAccountId);
        account.setEncryptedAccessToken(tokenEncryptionService.encrypt(rawAccessToken));
        account.setEncryptedRefreshToken(tokenEncryptionService.encryptNullable(rawRefreshToken));
        account.setTokenExpiresAt(Instant.now().plusSeconds(3600));
        account.setGrantedScopes(
                "https://www.googleapis.com/auth/youtube.readonly https://www.googleapis.com/auth/yt-analytics.readonly"
        );
        account.setStatus(SocialConnectionStatus.ACTIVE);
        return account;
    }
}
