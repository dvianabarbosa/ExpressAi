package com.expressai.persistence.manager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.application.port.out.DashboardLocks;
import com.expressai.application.port.out.DashboardLocks.Target;
import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.application.port.out.ManagerLinks;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.id.UserId;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import com.expressai.persistence.instagrampost.InstagramPostRepositoryAdapter;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({JdbcDashboardLocks.class, JdbcManagerLinks.class, InstagramPostRepositoryAdapter.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DashboardLocksIT extends AbstractPostgresIntegrationTest {
  @Autowired JdbcTemplate db;
  @Autowired DashboardLocks locks;
  @Autowired ManagerLinks lines;
  @Autowired InstagramPostRepository posts;
  private static final BotId ACTIVE = BotId.of("scope-active");
  private static final BotId SIBLING = BotId.of("scope-sibling");
  private static final BotId OTHER = BotId.of("scope-other");

  @BeforeEach
  void seed() {
    for (String user : List.of("scope-a", "scope-b")) {
      db.update("INSERT INTO users (id,email,created_at,updated_at) VALUES (?,?,now(),now())",
          user, user + "@example.test");
    }
    for (BotId bot : List.of(ACTIVE, SIBLING, OTHER)) {
      db.update("INSERT INTO bots (id,user_id,name,personality,created_at,updated_at)"
          + " VALUES (?,?,'Bot','p',now(),now())", bot.value(), bot.equals(OTHER) ? "scope-b" : "scope-a");
    }
    db.update("INSERT INTO instagram_posts (id,bot_id,status,palette,created_at,slides)"
        + " VALUES ('scope-row',?,'DRAFT','blue',now(),'[]')", ACTIVE.value());
    db.update("INSERT INTO daily_manual_orders (id,bot_id,service_date,rations,created_at)"
        + " VALUES ('scope-row',?,current_date,2,now())", ACTIVE.value());
    db.update("INSERT INTO bot_knowledge_entries (id,bot_id,title,body,source,created_at,updated_at)"
        + " VALUES ('scope-row',?,'Title','Body','OWNER',now(),now())", ACTIVE.value());
    db.update("INSERT INTO announcement_schedules (id,bot_id,name,template_name,language,send_days,"
        + "send_hour,send_minute,timezone,created_at,updated_at)"
        + " VALUES ('scope-row',?,'Weekly','sale','en','FRIDAY',9,0,'UTC',now(),now())", ACTIVE.value());
    db.update("INSERT INTO broadcasts (id,bot_id,template_name,language,created_at)"
        + " VALUES ('scope-row',?,'sale','en',now())", ACTIVE.value());
    db.update("INSERT INTO api_keys (id,bot_id,name,key_prefix,last4,key_hash,created_at)"
        + " VALUES ('scope-row',?,'Stock','prefix','1234',repeat('a',64),now())", ACTIVE.value());
    db.update("INSERT INTO integrations (id,bot_id,type) VALUES ('scope-row',?,'SMTP')", ACTIVE.value());
    catalog("scope-row", ACTIVE);
  }

  private void catalog(String row, BotId bot) {
    db.update("INSERT INTO bot_assets (id,bot_id,user_id,asset_type,name,created_at,updated_at)"
        + " VALUES (?,?,'scope-a','CATALOG','Shop',now(),now())", row, bot.value());
    db.update("INSERT INTO catalog_metadata (bot_asset_id,meta_catalog_id,business_id)"
        + " VALUES (?,'scope-catalog','business')", row);
  }

  @AfterEach
  void clear() {
    db.update("DELETE FROM bots WHERE user_id IN ('scope-a','scope-b')");
    db.update("DELETE FROM users WHERE id IN ('scope-a','scope-b')");
  }

  @Test
  void everyTargetIsScopedInSql() {
    for (Target target : Target.values()) {
      String version = lines.withBotLock(ACTIVE, () -> locks.version(ACTIVE, target, "scope-row"));
      assertThat(version).isNotBlank();
      for (BotId other : List.of(SIBLING, OTHER)) {
        assertThatThrownBy(() -> lines.withBotLock(other, () -> locks.version(other, target, "scope-row")))
            .isInstanceOf(EmptyResultDataAccessException.class);
      }
    }
    assertThat(locks.exclusiveCatalog(ACTIVE, "scope-catalog")).isTrue();
    assertThat(locks.exclusiveCatalog(OTHER, "scope-catalog")).isFalse();
    catalog("scope-copy", SIBLING);
    assertThat(locks.exclusiveCatalog(ACTIVE, "scope-catalog")).isFalse();
  }

  @Test
  void publishingClaimAndOwnerLimitSerializeAcrossTransactions() throws Exception {
    var id = InstagramPostId.of("scope-row");
    var owner = UserId.of("scope-a");
    var held = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    var started = new CountDownLatch(2);
    try (var pool = Executors.newFixedThreadPool(3)) {
      var first = pool.submit(() -> lines.withBotLock(ACTIVE, () -> {
        locks.lockOwner(owner);
        String version = locks.version(ACTIVE, Target.POST, id.value());
        held.countDown();
        try {
          assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException interrupted) {
          throw new AssertionError(interrupted);
        }
        assertThat(posts.claimForPublishing(id)).isTrue();
        return version;
      }));
      try {
        assertThat(held.await(5, TimeUnit.SECONDS)).isTrue();
        var scheduler = pool.submit(() -> {
          started.countDown();
          return posts.claimForPublishing(id);
        });
        var sibling = pool.submit(() -> lines.withBotLock(SIBLING, () -> {
          started.countDown();
          locks.lockOwner(owner);
          return true;
        }));
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
        assertThatThrownBy(() -> scheduler.get(150, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
        assertThatThrownBy(() -> sibling.get(150, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
        release.countDown();
        String version = first.get(5, TimeUnit.SECONDS);
        assertThat(scheduler.get(5, TimeUnit.SECONDS)).isFalse();
        assertThat(sibling.get(5, TimeUnit.SECONDS)).isTrue();
        String after = lines.withBotLock(ACTIVE, () -> locks.version(ACTIVE, Target.POST, id.value()));
        assertThat(after).isNotEqualTo(version);
      } finally {
        release.countDown();
      }
    }
  }
}
