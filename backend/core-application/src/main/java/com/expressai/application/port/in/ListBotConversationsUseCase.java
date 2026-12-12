package com.expressai.application.port.in;

import com.expressai.domain.entity.Conversation;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.List;

/**
 * The dashboard's conversation list for one bot: every visible customer thread, plus every
 * OWNER_ADMIN thread whose number is NOT the bot's live admin phone (spec
 * 2026-09-05-unlink-and-paused-visibility, v2). The kind is sticky and stays so — visibility is
 * derived at read time from {@code bots.admin_phone}, the way the ingest router decides admin
 * access — so an owner who unlinked to play a customer sees the thread again, paused state and
 * all, and can resume it. A currently linked owner thread stays hidden as before.
 */
public interface ListBotConversationsUseCase {

  /** Authorized against the bot's owner. Order is not significant; the dashboard sorts. */
  List<Listed> list(UserId requesterId, BotId botId);

  /** {@code ownerThread} is true for an unlinked OWNER_ADMIN row, so the dashboard can label it. */
  record Listed(Conversation conversation, boolean ownerThread) {}
}
