package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.InstagramOAuthClient;
import com.expressai.application.port.out.InstagramOAuthClient.LongLivedToken;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class RefreshInstagramTokensServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");

  private final BotRepository bots = mock(BotRepository.class);
  private final InstagramOAuthClient oauth = mock(InstagramOAuthClient.class);
  private final Clock clock = () -> NOW;
  private final RefreshInstagramTokensService service =
      new RefreshInstagramTokensService(bots, oauth, clock);

  @Test
  void refreshesExpiringTokenAndSavesBot() {
    Bot bot = Bot.create(BotId.of("b1"), UserId.of("u1"), "Shop", "p", NOW);
    bot.connectInstagram("ig_user_1", "shophandle", "old_token", NOW.plusSeconds(5 * 86_400), NOW);

    when(bots.findAllInstagramConnected()).thenReturn(List.of(bot));
    when(oauth.refresh("old_token")).thenReturn(new LongLivedToken("new_token", 60 * 86_400));

    var result = service.run();

    assertThat(result.considered()).isEqualTo(1);
    assertThat(result.refreshed()).isEqualTo(1);
    assertThat(result.failed()).isEqualTo(0);
    assertThat(bot.instagramAccessToken()).contains("new_token");
    verify(bots).save(bot);
  }
}
