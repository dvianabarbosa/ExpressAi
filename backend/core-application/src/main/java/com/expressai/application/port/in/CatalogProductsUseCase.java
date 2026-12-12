package com.expressai.application.port.in;

import com.expressai.application.port.out.MetaCatalogGateway.CatalogProduct;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.List;
import java.util.Objects;

/** Product management against the bot's attached Meta catalog. Meta is the source of truth: reads
 *  go through the product cache, writes go to Graph and invalidate it. */
public interface CatalogProductsUseCase {

  List<CatalogProduct> list(Query query);
  CatalogProduct create(CreateCommand command);
  CatalogProduct update(UpdateCommand command);
  void delete(DeleteCommand command);

  record Query(UserId requestingUser, BotId botId) {
    public Query { Objects.requireNonNull(requestingUser); Objects.requireNonNull(botId); }
  }

  record CreateCommand(UserId requestingUser, BotId botId, String name, String description, long amountMinor,
      String currency, boolean available, Integer inventory, String category, String imageUrl) {
    public CreateCommand {
      Objects.requireNonNull(requestingUser); Objects.requireNonNull(botId);
      if (name == null || name.isBlank()) throw new IllegalArgumentException("name must not be blank");
      if (amountMinor < 0) throw new IllegalArgumentException("amountMinor must be >= 0");
      if (currency == null || currency.trim().length() != 3) throw new IllegalArgumentException("currency must be a 3-letter code");
      if (inventory != null && inventory < 0) throw new IllegalArgumentException("inventory must be >= 0");
      if (category != null && category.length() > 24) throw new IllegalArgumentException("category must be at most 24 characters");
      if (imageUrl == null || imageUrl.isBlank()) throw new IllegalArgumentException("imageUrl is required");
      currency = currency.trim().toUpperCase(java.util.Locale.ROOT);
    }
  }

  record UpdateCommand(UserId requestingUser, BotId botId, String retailerId, String name, String description,
      Long amountMinor, String currency, Boolean available, Integer inventory, String category, String imageUrl) {
    public UpdateCommand {
      Objects.requireNonNull(requestingUser); Objects.requireNonNull(botId);
      if (retailerId == null || retailerId.isBlank()) throw new IllegalArgumentException("retailerId must not be blank");
      if (name != null && name.isBlank()) throw new IllegalArgumentException("name must not be blank");
      if (amountMinor != null && amountMinor < 0) throw new IllegalArgumentException("amountMinor must be >= 0");
      if (currency != null && currency.trim().length() != 3) throw new IllegalArgumentException("currency must be a 3-letter code");
      if (inventory != null && inventory < 0) throw new IllegalArgumentException("inventory must be >= 0");
      if (category != null && category.length() > 24) throw new IllegalArgumentException("category must be at most 24 characters");
      if (currency != null) currency = currency.trim().toUpperCase(java.util.Locale.ROOT);
    }
  }

  record DeleteCommand(UserId requestingUser, BotId botId, String retailerId) {
    public DeleteCommand {
      Objects.requireNonNull(requestingUser); Objects.requireNonNull(botId);
      if (retailerId == null || retailerId.isBlank()) throw new IllegalArgumentException("retailerId must not be blank");
    }
  }
}
