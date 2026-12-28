package com.expressai.application.service;

import static com.expressai.application.service.DashboardActions.require;

import com.expressai.application.port.in.DeleteInstagramPostUseCase;
import com.expressai.application.port.in.EditInstagramPostUseCase;
import com.expressai.application.port.in.GenerateInstagramPostUseCase;
import com.expressai.application.port.in.RegenerateSlideDesignUseCase;
import com.expressai.application.port.in.RegenerateSlidePhotoUseCase;
import com.expressai.application.port.in.ReplaceInstagramPostImageUseCase;
import com.expressai.application.port.in.ReplaceSlidePhotoUseCase;
import com.expressai.application.port.in.RetryInstagramGenerationUseCase;
import com.expressai.application.port.in.ScheduleInstagramPostUseCase;
import com.expressai.application.port.out.DashboardLocks;
import com.expressai.application.service.DashboardChanges.Change;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.enums.DesignMode;
import com.expressai.domain.enums.InstagramPostStatus;
import com.expressai.domain.id.InstagramPostId;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.stream.IntStream;
import org.springframework.stereotype.Component;

@Component
public record DashboardInstagram(DashboardReads reads, DashboardLocks locks,
    GenerateInstagramPostUseCase generate, EditInstagramPostUseCase edit,
    PublishInstagramLabPostService publisher, ScheduleInstagramPostUseCase schedules,
    RetryInstagramGenerationUseCase retry, DeleteInstagramPostUseCase delete,
    ReplaceInstagramPostImageUseCase replace, ReplaceSlidePhotoUseCase photos,
    RegenerateSlidePhotoUseCase regeneratePhoto, RegenerateSlideDesignUseCase regenerateDesign) {

  Change prepare(DashboardRequest r) {
    var bot = r.bot();
    var user = bot.ownerId();
    var id = bot.id();
    require(bot.hasCapability(Bot.CAPABILITY_INSTAGRAM_LAB));
    String account = " · Instagram @" + bot.instagramUsername().orElseThrow();
    if (r.action() == DashboardActions.CREATE_POST) {
      var mode = DesignMode.valueOf(r.text("mode"));
      var cmd = new GenerateInstagramPostUseCase.Command(user, id, r.text("brief_text"),
          r.text("design"), r.flag("carousel"), mode);
      var plan = reads.users().findById(user).filter(u -> u.id().equals(user)).orElseThrow().plan();
      require(reads.quotas().unlimited(plan) || reads.posts().countCreatedByOwnerSince(user,
          InstagramLabQuotas.monthStartUtc(reads.clock().now())) < reads.quotas().monthlyQuota(plan));
      return r.external(r.say("Generar borrador", "Generate draft", "Generar esborrany") + account
          + " · " + mode + " · " + r.say("Carrusel", "Carousel", "Carrusel") + " = " + r.yes("carousel")
          + "\n" + cmd.ownerNote() + "\n" + cmd.designNote(), plan.name(), () -> generate.generate(cmd));
    }

    var target = InstagramPostId.of(r.text("post_id"));
    String version = locks.version(id, DashboardLocks.Target.POST, target.value());
    var post = reads.posts().findById(target)
        .filter(p -> id.equals(p.botId()) && target.equals(p.id())).orElseThrow();
    String label = account + " [" + target.value() + "]" + pictures(post, r);
    String content = label + "\n" + PublishInstagramLabPostService.publishedCaption(post);
    if (r.action() == DashboardActions.DELETE_POST) {
      require(post.status() != InstagramPostStatus.GENERATING && post.status() != InstagramPostStatus.PUBLISHING);
      return new Change(r.say("Eliminar del estudio", "Delete from Lab", "Eliminar de l’estudi") + content,
          version, () -> delete.delete(new DeleteInstagramPostUseCase.Command(user, id, target)));
    }
    if (r.action() == DashboardActions.RETRY_POST) {
      require(post.status() == InstagramPostStatus.FAILED && post.slides().isEmpty());
      return r.external(r.say("Regenerar borrador", "Retry draft", "Regenerar esborrany") + label
          + " · " + post.designMode() + "\n" + post.ownerNote().orElse("") + "\n" + post.designNote().orElse(""),
          version, () -> retry.retry(new RetryInstagramGenerationUseCase.Command(user, id, target)));
    }
    require(post.isEditable());
    if (r.action() == DashboardActions.CANCEL_POST) {
      return new Change(r.say("Cancelar publicación", "Cancel publication", "Cancel·lar publicació")
          + " · " + post.scheduledAt().orElseThrow().atZone(ZoneId.of(post.scheduledTimezone().orElseThrow()))
          + content, version, () -> schedules.cancel(user, id, target));
    }
    if (r.action() == DashboardActions.SCHEDULE_POST || r.action() == DashboardActions.PUBLISH_POST) {
      require(bot.isInstagramConnected() && bot.hasCapability(Bot.CAPABILITY_INSTAGRAM));
      if (r.action() == DashboardActions.PUBLISH_POST) {
        return new Change(r.say("Publicar ahora", "Publish now", "Publicar ara") + content, version,
            () -> require(publisher.publishClaimed(bot, post).status() == InstagramPostStatus.PUBLISHED),
            true, "", () -> require(reads.posts().claimForPublishing(target)));
      }
      var local = LocalDateTime.parse(r.text("date_time"));
      ZoneId zone = ZoneId.of(r.zone());
      require(zone.getRules().getValidOffsets(local).size() == 1);
      var at = local.atZone(zone);
      var now = reads.clock().now();
      require(at.toInstant().isAfter(now) && !at.toInstant().isAfter(
          now.plus(Duration.ofDays(InstagramPost.MAX_SCHEDULE_HORIZON_DAYS))));
      return new Change(r.say("Programar", "Schedule", "Programar") + " · " + at + content, version,
          () -> schedules.schedule(new ScheduleInstagramPostUseCase.Command(user, id, target, local, r.zone())));
    }

    if (post.scheduledAt().isPresent()) throw new DashboardRequest.NeedsDashboard();
    if (r.action() == DashboardActions.EDIT_POST) {
      var slides = IntStream.range(0, post.slides().size()).mapToObj(i -> {
        var s = post.slides().get(i);
        return new EditInstagramPostUseCase.SlideEdit(s.templateKey(), s.fields(), i);
      }).toList();
      var cmd = new EditInstagramPostUseCase.Command(user, id, target, post.palette(), slides,
          r.text("caption"), r.list("hashtags"));
      return r.external(r.say("Reemplazar texto", "Replace caption", "Reemplaçar text") + label
          + "\n" + cmd.caption() + "\n" + String.join(" ", cmd.hashtags()), version, () -> edit.edit(cmd));
    }

    int slide = r.number("slide") - 1;
    require(slide >= 0 && slide < post.slides().size());
    String which = " #" + (slide + 1) + label + r.attachment();
    var file = r.file();
    return switch (r.action()) {
      case REPLACE_IMAGE -> {
        require("image/jpeg".equals(file.mime()));
        yield r.external(r.say("Reemplazar imagen", "Replace image", "Reemplaçar imatge") + which,
            version, () -> replace.replace(new ReplaceInstagramPostImageUseCase.Command(
                user, id, target, slide, file.bytes())));
      }
      case REPLACE_PHOTO -> {
        require(file.image());
        yield r.external(r.say("Reemplazar foto", "Replace photo", "Reemplaçar foto") + which,
            version, () -> photos.replace(new ReplaceSlidePhotoUseCase.Command(
                user, id, target, slide, file.bytes(), file.mime())));
      }
      case REGENERATE_PHOTO -> r.external(r.say("Regenerar foto", "Regenerate photo", "Regenerar foto")
          + which, version, () -> regeneratePhoto.regenerate(
              new RegenerateSlidePhotoUseCase.Command(user, id, target, slide)));
      case REGENERATE_DESIGN -> r.external(r.say("Regenerar diseño", "Regenerate design", "Regenerar disseny")
          + which, version, () -> regenerateDesign.regenerate(
              new RegenerateSlideDesignUseCase.Command(user, id, target, slide)));
      default -> throw new IllegalArgumentException();
    };
  }

  static String pictureId(InstagramPost.Slide slide) {
    return "#" + DashboardTools.hash(slide.imageKey()).substring(0, 12);
  }

  private static String pictures(InstagramPost post, DashboardRequest r) {
    StringBuilder out = new StringBuilder();
    int index = 0;
    for (var slide : post.slides()) {
      out.append("\n").append(r.say("Imagen", "Picture", "Imatge")).append(" ").append(++index)
          .append(" · ").append(slide.templateKey()).append(" · ").append(pictureId(slide));
      if (slide.customImage()) out.append(r.say(" (subida)", " (uploaded)", " (pujada)"));
    }
    return out.toString();
  }
}
