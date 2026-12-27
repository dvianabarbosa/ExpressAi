package com.expressai.persistence.bot;

import com.expressai.application.port.out.BotChangeLock;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
class JpaBotChangeLock implements BotChangeLock {
  private final JpaBotRepository jpa;
  private final TransactionTemplate transaction;

  JpaBotChangeLock(JpaBotRepository jpa, PlatformTransactionManager transactions) {
    this.jpa = jpa;
    this.transaction = new TransactionTemplate(transactions);
  }

  @Override
  public Bot during(BotId bot, Supplier<Bot> change) {
    return transaction.execute(status -> {
      // First statement of the transaction, so the change can only read the locked, current row.
      jpa.lockById(bot.value());
      return change.get();
    });
  }
}
