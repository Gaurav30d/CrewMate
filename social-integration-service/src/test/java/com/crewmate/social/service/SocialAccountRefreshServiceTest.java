package com.crewmate.social.service;

import com.crewmate.social.dto.SocialAccountResponse;
import com.crewmate.social.dto.YouTubeChannelInfo;
import com.crewmate.social.entity.SocialAccount;
import com.crewmate.social.entity.SocialConnectionStatus;
import com.crewmate.social.entity.SocialPlatform;
import com.crewmate.social.exception.GoogleAuthorizationRevokedException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SocialAccountRefreshServiceTest {

    @Mock
    private SocialAccountService socialAccountService;

    @Mock
    private YouTubeAccessTokenResolver tokenResolver;

    @Mock
    private YouTubeChannelClient youTubeChannelClient;

    private SocialAccountRefreshService refreshService;

    @BeforeEach
    void setUp() {
        refreshService = new SocialAccountRefreshService(
                socialAccountService,
                tokenResolver,
                youTubeChannelClient
        );
    }

    @Test
    void refreshesChannelDetailsUsingSharedTokenResolverAndUpdatesAccountMetadata() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        SocialAccount account = new SocialAccount();
        account.setId(accountId);
        account.setUserId(userId);
        account.setPlatform(SocialPlatform.YOUTUBE);
        account.setStatus(SocialConnectionStatus.ACTIVE);

        YouTubeChannelInfo updatedChannel = new YouTubeChannelInfo(
                "UC_1", "Just Being Gaurav Live", "https://www.youtube.com/channel/UC_1"
        );
        SocialAccountResponse expected = new SocialAccountResponse(
                accountId,
                SocialPlatform.YOUTUBE,
                "UC_1",
                "Just Being Gaurav Live",
                "https://www.youtube.com/channel/UC_1",
                SocialConnectionStatus.ACTIVE,
                List.of("https://www.googleapis.com/auth/youtube.readonly"),
                Instant.now().plusSeconds(3600),
                Instant.now().minusSeconds(3600),
                Instant.now()
        );

        when(socialAccountService.getOwnedAccount(userId, accountId)).thenReturn(account);
        when(tokenResolver.executeWithValidAccessToken(eq(account), any()))
                .thenAnswer(inv -> {
                    Function<String, YouTubeChannelInfo> action = inv.getArgument(1);
                    return action.apply("ya29.resolved-token");
                });
        when(youTubeChannelClient.fetchAuthenticatedChannelForRefresh("ya29.resolved-token"))
                .thenReturn(updatedChannel);
        when(socialAccountService.updateRefreshedChannelDetails(userId, accountId, updatedChannel))
                .thenReturn(expected);

        SocialAccountResponse response = refreshService.refreshAccount(userId, accountId);

        assertThat(response.externalAccountName()).isEqualTo("Just Being Gaurav Live");
        verify(tokenResolver).executeWithValidAccessToken(eq(account), any());
        verify(socialAccountService).updateRefreshedChannelDetails(userId, accountId, updatedChannel);
    }

    @Test
    void propagatesRevocationErrorFromTokenResolverWithoutUpdatingChannelDetails() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        SocialAccount account = new SocialAccount();
        account.setId(accountId);
        account.setUserId(userId);
        account.setPlatform(SocialPlatform.YOUTUBE);

        when(socialAccountService.getOwnedAccount(userId, accountId)).thenReturn(account);
        when(tokenResolver.executeWithValidAccessToken(eq(account), any()))
                .thenThrow(new GoogleAuthorizationRevokedException());

        assertThatThrownBy(() -> refreshService.refreshAccount(userId, accountId))
                .isInstanceOf(GoogleAuthorizationRevokedException.class);
        verifyNoInteractions(youTubeChannelClient);
    }
}
