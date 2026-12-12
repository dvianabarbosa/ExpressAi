package com.expressai.application.service;

import com.expressai.application.port.in.DeleteInstagramPostUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.enums.InstagramPostStatus;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import java.util.Objects;
import org.springframework.stereotype.Service;

/** Permanently deletes an Instagram Lab post.
 *
 *  <p>Mirrors the owner/capability/pair guard every sibling Lab service applies before touching a
 *  post (see {@code EditInstagramPostService}, {@code PublishInstagramLabPostService}, {@code
 *  ScheduleInstagramPostService}, {@code InstagramPostPreviewUrlService}) — kept here rather than
 *  in the web layer so the "post belongs to this bot" invariant has exactly one home per verb,
 *  not a copy that lives apart from its four siblings and is the one most likely to be missed
 *  when that invariant changes. Deleting a post does not remove its rendered object from storage;
 *  that is out of scope for this use case. */
@Service
public final class DeleteInstagramPostService implements DeleteInstagramPostUseCase {

  private final BotRepository bots;
  private final InstagramPostRepository posts;

  public DeleteInstagramPostService(BotRepository bots, InstagramPostRepository posts) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.posts = Objects.requireNonNull(posts, "posts");
  }

  @Override
  public void delete(Command command) {
    BotId botId = command.botId();
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    bot.assertOwnedBy(command.requesterId());
    if (!bot.hasCapability(Bot.CAPABILITY_INSTAGRAM_LAB)) {
      throw new CapabilityNotProvisionedException(botId, Bot.CAPABILITY_INSTAGRAM_LAB);
    }

    InstagramPostId postId = command.postId();
    InstagramPost post = posts.findById(postId)
        .orElseThrow(() -> new IllegalArgumentException("Instagram post not found: " + postId));
    // Never trust the {botId, postId} pair handed in from the path.
    if (!post.botId().equals(botId)) {
      throw new IllegalArgumentException(
          "Instagram post " + postId + " does not belong to bot " + botId);
    }
    // The generation worker is still holding this id: it will complete or fail the row on its
    // own thread, and deleting the row underneath it either resurrects it on the next save or
    // strands the objects that generation already uploaded. FAILED and every other status stay
    // deletable — this refuses only the window where something else is still writing.
    if (post.status() == InstagramPostStatus.GENERATING) {
      throw new IllegalStateException(
          "this post is still generating — wait for it to finish or fail");
    }
    posts.delete(postId);
  }
}
