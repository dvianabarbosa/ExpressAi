package com.expressai.application.service.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.AiGateway.KnowledgeDocument;
import com.expressai.application.port.out.AiGateway.TextKnowledge;
import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.application.port.out.BotDocumentStorageGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.BusinessProfile;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class BotKnowledgeLoaderTest {

  private static final Instant NOW = Instant.parse("2026-09-03T10:00:00Z");

  @Mock private BotAssetRepository assets;
  @Mock private BotDocumentStorageGateway storage;

  private Bot botWithSite() {
    Bot bot = Bot.create(BotId.of("b"), UserId.of("u"), "Ana", "p", NOW);
    bot.setBusinessProfile(new BusinessProfile("https://ana.example", null, null, null, null,
        null, null, null), NOW);
    return bot;
  }

  @Test
  void aReadyBriefRidesAsATextDocumentNamedAfterTheSite() {
    Bot bot = botWithSite();
    bot.completeWebsiteFetch("We cook.", NOW);
    when(assets.findDocumentsByBotId(bot.id())).thenReturn(List.of());

    List<KnowledgeDocument> docs = new BotKnowledgeLoader(assets, storage).loadKnowledgeDocs(bot);

    assertThat(docs).containsExactly(new TextKnowledge("website: https://ana.example", "We cook."));
  }

  @Test
  void theAssistantsNotesRideAsOneTextDocumentAndNoNotesAddNothing() {
    Bot bot = Bot.create(BotId.of("b"), UserId.of("u"), "Ana", "p", NOW);
    when(assets.findDocumentsByBotId(bot.id())).thenReturn(List.of());
    var entries = org.mockito.Mockito.mock(
        com.expressai.application.port.out.BotKnowledgeEntryRepository.class);
    BotKnowledgeLoader loader = new BotKnowledgeLoader(assets, storage);
    loader.setEntries(entries);
    assertThat(loader.loadKnowledgeDocs(bot)).isEmpty();

    when(entries.findByBot(bot.id())).thenReturn(List.of(
        new com.expressai.domain.entity.BotKnowledgeEntry("k1", bot.id(), "Parking",
            "Behind the shop.",
            com.expressai.domain.entity.BotKnowledgeEntry.Source.OWNER, NOW, NOW),
        new com.expressai.domain.entity.BotKnowledgeEntry("k2", bot.id(), "Dogs", "Welcome.",
            com.expressai.domain.entity.BotKnowledgeEntry.Source.SUPERVISOR, NOW, NOW)));

    assertThat(loader.loadKnowledgeDocs(bot)).containsExactly(new TextKnowledge(
        "assistant notes", "## Parking\nBehind the shop.\n\n## Dogs\nWelcome."));
  }

  @Test
  void aPendingOrFailedFetchAddsNothing() {
    Bot bot = botWithSite();
    when(assets.findDocumentsByBotId(bot.id())).thenReturn(List.of());
    assertThat(new BotKnowledgeLoader(assets, storage).loadKnowledgeDocs(bot)).isEmpty();

    bot.failWebsiteFetch("404", NOW);
    assertThat(new BotKnowledgeLoader(assets, storage).loadKnowledgeDocs(bot)).isEmpty();
  }
}
