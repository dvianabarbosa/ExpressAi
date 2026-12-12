package com.expressai.persistence.instagrampost;

import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.enums.DesignMode;
import com.expressai.domain.enums.InstagramPostStatus;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class InstagramPostRepositoryAdapter implements InstagramPostRepository {

  private final JpaInstagramPostRepository jpa;

  public InstagramPostRepositoryAdapter(JpaInstagramPostRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  @Transactional
  public InstagramPost save(InstagramPost post) {
    jpa.save(toEntity(post));
    return post;
  }

  @Override
  public Optional<InstagramPost> findById(InstagramPostId id) {
    return jpa.findById(id.value()).map(InstagramPostRepositoryAdapter::toDomain);
  }

  @Override
  public List<InstagramPost> findByBotId(BotId botId, int limit) {
    return jpa.findByBotIdOrderByCreatedAtDesc(botId.value(), Limit.of(limit)).stream()
        .map(InstagramPostRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public List<InstagramPost> findRecentPublished(BotId botId, int limit) {
    return jpa
        .findByBotIdAndStatusOrderByPublishedAtDesc(
            botId.value(), InstagramPostStatus.PUBLISHED.name(), Limit.of(limit))
        .stream()
        .map(InstagramPostRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public List<InstagramPost> findDueScheduled(Instant now, int limit) {
    return jpa
        .findByStatusAndScheduledAtLessThanEqualOrderByScheduledAtAsc(
            InstagramPostStatus.SCHEDULED.name(), now, Limit.of(limit))
        .stream()
        .map(InstagramPostRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  @Transactional
  public boolean claimForPublishing(InstagramPostId id) {
    return jpa.claim(id.value()) == 1;
  }

  @Override
  public int countCreatedSince(BotId botId, Instant since) {
    return jpa.countByBotIdAndCreatedAtGreaterThanEqual(botId.value(), since);
  }

  @Override
  public int countCreatedByOwnerSince(UserId ownerId, Instant since) {
    return jpa.countCreatedByOwnerSince(ownerId.value(), since);
  }

  @Override
  public List<InstagramPost> findStuckGenerating(Instant before, int limit) {
    return jpa.findByStatusAndGenerationStartedAtLessThanOrderByGenerationStartedAtAsc(
            InstagramPostStatus.GENERATING.name(), before, Limit.of(limit))
        .stream().map(InstagramPostRepositoryAdapter::toDomain).toList();
  }

  @Override
  @Transactional
  public void delete(InstagramPostId id) {
    if (id == null) {
      return;
    }
    jpa.deleteById(id.value());
  }

  private static InstagramPostJpaEntity toEntity(InstagramPost post) {
    return new InstagramPostJpaEntity(
        post.id().value(), post.botId().value(), post.status().name(),
        post.generationStartedAt().orElse(null),
        post.palette(), slideRows(post), post.carouselRequested(), post.designMode().name(),
        post.caption(), post.hashtags(),
        post.ownerNote().orElse(null), post.designNote().orElse(null),
        post.scheduledAt().orElse(null),
        post.scheduledTimezone().orElse(null), post.igMediaId().orElse(null),
        post.publishedAt().orElse(null), post.failureReason().orElse(null), post.createdAt());
  }

  private static List<SlideListJsonConverter.SlideJson> slideRows(InstagramPost post) {
    return post.slides().stream().map(slide -> {
      SlideListJsonConverter.SlideJson row = new SlideListJsonConverter.SlideJson();
      row.templateKey = slide.templateKey();
      row.fields = slide.fields();
      row.imageKey = slide.imageKey();
      row.customImage = slide.customImage();
      row.photoKey = slide.photoKey();
      return row;
    }).toList();
  }

  private static InstagramPost toDomain(InstagramPostJpaEntity row) {
    List<InstagramPost.Slide> slides = row.getSlides().stream()
        .map(s -> new InstagramPost.Slide(
            s.templateKey, s.fields == null ? Map.of() : s.fields, s.imageKey, s.customImage,
            s.photoKey))
        .toList();
    return InstagramPost.rehydrate(
        InstagramPostId.of(row.getId()), BotId.of(row.getBotId()), row.getPalette(), slides,
        row.getCaption(), row.getHashtags(), row.getOwnerNote(), row.getDesignNote(),
        InstagramPostStatus.valueOf(row.getStatus()), row.getGenerationStartedAt(),
        row.getScheduledAt(), row.getScheduledTimezone(), row.getIgMediaId(), row.getPublishedAt(),
        row.getFailureReason(), row.getCreatedAt(), row.isCarouselRequested(),
        DesignMode.valueOf(row.getDesignMode()));
  }
}
