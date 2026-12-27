package com.expressai.persistence.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.expressai.domain.exception.AssistantConflictException;
import com.expressai.application.product.ProductFlavorPolicy;
import com.expressai.application.port.in.RefreshWebsiteKnowledgeUseCase;
import com.expressai.application.port.in.UpdateBotSettingsUseCase.Command;
import com.expressai.application.port.out.BotChangeLock;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.InstructionVersionRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.application.port.out.WabaAppSubscriptionGateway;
import com.expressai.application.service.UpdateBotSettingsService;
import com.expressai.application.service.support.InstructionEdits;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstructionVersion;
import com.expressai.domain.entity.InstructionVersion.Source;
import com.expressai.domain.entity.User;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.domain.valuetype.VoicemailProvisioning;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** An approved change must survive whatever else is saving the same bot. Real commits, so no
 *  surrounding test transaction. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({JdbcInstructionVersionRepository.class})
@ComponentScan({"com.expressai.persistence.bot", "com.expressai.persistence.user"})
class ApprovedChangeRaceIT extends AbstractPostgresIntegrationTest {
  private static final Instant T = Instant.parse("2026-12-27T10:00:00Z");

  @Autowired BotRepository bots;
  @Autowired UserRepository users;
  @Autowired InstructionVersionRepository versions;
  @Autowired BotChangeLock lock;

  private UserId owner;
  private BotId id;

  @BeforeEach
  void seed() {
    owner = UserId.of("u_race_" + UUID.randomUUID());
    id = BotId.of("b_race_" + UUID.randomUUID());
    users.save(User.newSignup(owner, Email.of(id.value() + "@example.com"), T));
    bots.save(Bot.create(id, owner, "B", "A", T));
  }

  private UpdateBotSettingsService service(InstructionVersionRepository history) {
    return new UpdateBotSettingsService(bots, () -> T, new ProductFlavorPolicy("EXPRESSAI"),
        mock(RefreshWebsiteKnowledgeUseCase.class), mock(WabaAppSubscriptionGateway.class),
        org.mockito.Mockito.mock(com.expressai.application.port.out.WabaPhoneNumberDirectory.class), history, () -> UUID.randomUUID().toString(), lock);
  }

  private Command approval(String text) {
    return new Command(owner, id).source(Source.MANAGER)
        .expectedBaseHash(InstructionEdits.hash("A")).personality(text);
  }

  @Test
  void onlyOneOfManySimultaneousApprovalsOfTheSameTextWins() throws Exception {
    int racers = 6;
    var gate = new CyclicBarrier(racers);
    List<Callable<String>> work = new ArrayList<>();
    for (int i = 0; i < racers; i++) {
      String text = "text " + i;
      work.add(() -> {
        gate.await();
        try {
          return service(versions).update(approval(text)).personality();
        } catch (AssistantConflictException stale) {
          return "stale";
        }
      });
    }
    var results = new ArrayList<String>();
    try (var pool = Executors.newFixedThreadPool(racers)) {
      for (var done : pool.invokeAll(work)) results.add(done.get());
    }
    var winners = results.stream().filter(r -> !r.equals("stale")).toList();
    assertThat(winners).hasSize(1);
    assertThat(bots.findById(id).orElseThrow().personality()).isEqualTo(winners.getFirst());
    assertThat(versions.recent(id, 50)).extracting(InstructionVersion::body).containsExactly("A");
  }

  @Test
  void aSlowUnrelatedSaveKeepsWhatWasApprovedMeanwhile() {
    Bot slow = bots.findById(id).orElseThrow();
    service(versions).update(approval("approved").name("New").language("en")
        .timezone("America/New_York").profileChanges(java.util.Map.of("street", "Calle Mayor 12",
            "website", "https://new.example")));
    slow.changeAvatar("https://cdn.example/new.png", T);
    bots.save(slow);
    Bot now = bots.findById(id).orElseThrow();
    assertThat(now.avatarUrl()).contains("https://cdn.example/new.png");
    assertThat(now.personality()).isEqualTo("approved");
    assertThat(now.name()).isEqualTo("New");
    assertThat(now.language()).isEqualTo("en");
    assertThat(now.timezone()).isEqualTo("America/New_York");
    assertThat(now.websiteKnowledge().isPending()).isTrue();
    assertThat(now.businessProfile().street()).isEqualTo("Calle Mayor 12");
  }

  @Test
  void aSlowSaveKeepsTheVoicemailProvisionedMeanwhile() {
    Bot slow = bots.findById(id).orElseThrow();
    Bot provisioner = bots.findById(id).orElseThrow();
    provisioner.restoreVoicemail(VoicemailProvisioning.pending("script", "phone-1", T));
    provisioner.completeVoicemail("media-1", T);
    bots.save(provisioner);

    slow.changeAvatar("https://cdn.example/slow.png", T);
    bots.save(slow);

    Bot now = bots.findById(id).orElseThrow();
    assertThat(now.avatarUrl()).contains("https://cdn.example/slow.png");
    assertThat(now.voicemail().mediaId()).isEqualTo("media-1");
  }

  @Test
  void aFailedChangeLeavesNoHistoryBehind() {
    service(versions).update(approval("B"));
    InstructionVersionRepository failing = mock(InstructionVersionRepository.class,
        org.mockito.AdditionalAnswers.delegatesTo(versions));
    org.mockito.Mockito.doThrow(new IllegalStateException("disk")).when(failing).trim(id, 50);
    org.assertj.core.api.Assertions.assertThatThrownBy(() -> service(failing)
        .update(new Command(owner, id).personality("C"))).isInstanceOf(IllegalStateException.class);
    assertThat(bots.findById(id).orElseThrow().personality()).isEqualTo("B");
    assertThat(versions.recent(id, 50)).extracting(InstructionVersion::body).containsExactly("A");
  }
}
