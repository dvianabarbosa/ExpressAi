package com.expressai.persistence.manager;

import com.expressai.application.port.out.DashboardLocks;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcDashboardLocks implements DashboardLocks {
  private final JdbcTemplate db;

  public JdbcDashboardLocks(JdbcTemplate db) {
    this.db = db;
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public String version(BotId bot, Target target, String id) {
    String table = switch (target) {
      case POST -> "instagram_posts";
      case ORDER -> "daily_manual_orders";
      case NOTE -> "bot_knowledge_entries";
      case SCHEDULE -> "announcement_schedules";
      case CAMPAIGN -> "broadcasts";
      case ASSET -> "bot_assets";
      case KEY -> "api_keys";
      case INTEGRATION -> "integrations";
    };
    return db.queryForObject("SELECT xmin::text FROM " + table
        + " WHERE bot_id = ? AND id = ? FOR UPDATE", String.class, bot.value(), id);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void lockOwner(UserId owner) {
    db.queryForObject("SELECT id FROM users WHERE id = ? FOR NO KEY UPDATE",
        String.class, owner.value());
  }

  @Override
  public boolean exclusiveCatalog(BotId bot, String catalogId) {
    return Boolean.TRUE.equals(db.queryForObject("""
        SELECT count(*) = 1 AND bool_and(a.bot_id = ?)
        FROM catalog_metadata m JOIN bot_assets a ON a.id = m.bot_asset_id
        WHERE m.meta_catalog_id = ?
        """, Boolean.class, bot.value(), catalogId));
  }
}
