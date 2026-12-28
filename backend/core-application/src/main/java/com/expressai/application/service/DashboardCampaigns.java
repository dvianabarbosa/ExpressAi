package com.expressai.application.service;

import static com.expressai.application.service.DashboardActions.require;
import static com.expressai.application.service.DashboardTools.hash;

import com.expressai.application.port.in.CreateMessageTemplateUseCase;
import com.expressai.application.port.in.DeleteBroadcastUseCase;
import com.expressai.application.port.in.DeleteMessageTemplateUseCase;
import com.expressai.application.port.in.EditMessageTemplateUseCase;
import com.expressai.application.port.in.ListMessageTemplatesUseCase.MessageTemplateView;
import com.expressai.application.port.in.ManageAnnouncementSchedulesUseCase;
import com.expressai.application.port.in.SendAnnouncementUseCase;
import com.expressai.application.port.in.UploadTemplateHeaderImageUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.DashboardLocks;
import com.expressai.application.port.out.DashboardLocks.Target;
import com.expressai.application.port.out.TemplateHeaderImageRepository;
import com.expressai.application.port.out.WhatsappTemplateGateway.TemplateCategory;
import com.expressai.application.service.DashboardChanges.Change;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.domain.enums.ConversationKind;
import com.expressai.domain.id.AnnouncementScheduleId;
import com.expressai.domain.id.BroadcastId;
import com.expressai.domain.id.ConversationId;
import java.time.DayOfWeek;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.springframework.stereotype.Component;

@Component
public record DashboardCampaigns(DashboardReads reads, DashboardLocks locks, BotRepository bots,
    SendAnnouncementUseCase announcements, DeleteBroadcastUseCase delete,
    CreateMessageTemplateUseCase create, EditMessageTemplateUseCase edit,
    DeleteMessageTemplateUseCase remove, UploadTemplateHeaderImageUseCase upload,
    TemplateHeaderImageRepository images) {

  void exclusive(Bot bot) {
    var owners = bots.findByWhatsappBusinessAccountId(bot.whatsappBusinessAccountId().orElseThrow());
    require(owners.size() == 1 && owners.getFirst().id().equals(bot.id())
        && owners.getFirst().ownerId().equals(bot.ownerId()));
  }

  List<MessageTemplateView> load(Bot bot, DashboardActions action) {
    if (!action.fields.contains("template")) return List.of();
    exclusive(bot);
    return reads.templates().list(bot.ownerId(), bot.id());
  }

  Change prepare(DashboardRequest r, List<MessageTemplateView> templates) {
    Bot bot = r.bot();
    var id = bot.id();
    var user = bot.ownerId();
    if (r.action() == DashboardActions.DELETE_CAMPAIGN) {
      var target = BroadcastId.of(r.text("campaign_id"));
      String version = locks.version(id, Target.CAMPAIGN, target.value());
      var report = reads.campaigns().report(user, id, target);
      require(target.value().equals(report.broadcastId()));
      return new Change(r.say("Eliminar informe", "Delete report", "Eliminar informe")
          + " [" + target.value() + "] · " + report.templateName() + " · " + report.createdAt()
          + " · " + report.total(), version, () -> delete.delete(user, id, target));
    }
    String previous = "";
    String version = "";
    AnnouncementScheduleId schedule = null;
    if (r.action().area.equals("schedules")) {
      require(bot.hasCapability(Bot.CAPABILITY_SCHEDULED_ANNOUNCEMENTS));
      if (r.action() != DashboardActions.CREATE_SCHEDULE) {
        var target = AnnouncementScheduleId.of(r.text("schedule_id"));
        version = locks.version(id, Target.SCHEDULE, target.value());
        var old = reads.schedules().list(new ManageAnnouncementSchedulesUseCase.Query(user, id))
            .stream().filter(s -> id.equals(s.botId()) && target.equals(s.id())).findFirst().orElseThrow();
        previous = " [" + target.value() + "] · " + DashboardChanges.oneLine(old.name());
        if (r.action() == DashboardActions.DELETE_SCHEDULE) {
          return new Change(r.say("Eliminar programación", "Delete schedule", "Eliminar programació")
              + previous + " · " + old.templateName(), version, () -> reads.schedules().delete(
                  new ManageAnnouncementSchedulesUseCase.DeleteCommand(user, id, target)));
        }
        schedule = target;
      }
    }
    exclusive(bot);
    String name = r.text("template");
    require(name.matches("[a-z0-9_]{1,512}"));
    var matches = templates.stream().filter(v -> name.equals(v.summary().name())).toList();
    var image = images.findByBotIdAndTemplateName(id, name);
    image.ifPresent(i -> require(id.equals(i.botId()) && name.equals(i.templateName())
        && TemplateHeaderImages.belongsTo(id.value(), i.storageKey())));
    version = hash(version, image, matches);
    if (r.action().area.equals("templates")) return template(r, matches, version);

    require(bot.whatsappPhoneNumberId().isPresent());
    var selected = matches.stream().filter(v -> r.text("language").equals(v.summary().language())).toList();
    require(selected.size() == 1);
    var view = selected.getFirst();
    var t = view.summary();
    require("APPROVED".equals(t.status()) && !t.otpButton()
        && ("MARKETING".equals(t.category()) || "UTILITY".equals(t.category()))
        && t.bodyText() != null && !t.bodyText().isBlank()
        && view.buttonActions().stream().allMatch(a -> id.equals(a.botId()) && name.equals(a.templateName())));
    if (t.incompletePreview()) throw new DashboardRequest.NeedsDashboard();
    String format = Objects.toString(t.headerFormat(), "");
    require(!format.equals("TEXT") || t.headerText() != null);
    require((format.isEmpty() || format.equals("TEXT") || format.equals("IMAGE"))
        && format.equals("IMAGE") == image.isPresent() && view.hasHeaderImage() == image.isPresent());
    var header = r.list("header_values");
    var body = r.list("body_values");
    require(t.headerParamCount() == header.size() && t.bodyParamCount() == body.size());
    String message = name + " · " + t.language() + " · " + bot.whatsappNumber().orElseThrow()
        + image.map(i -> "\n" + r.say("Imagen", "Image", "Imatge") + " #" + hash(i).substring(0, 12)).orElse("")
        + "\n" + render(t.headerText(), header) + "\n" + render(t.bodyText(), body)
        + "\n" + render(t.footerText(), List.of())
        + (t.quickReplyButtons().isEmpty() ? "" : "\n" + t.quickReplyButtons());
    List<String> payloads = t.unsubscribeButtonIndex() < 0 ? List.of()
        : IntStream.range(0, t.quickReplyButtons().size())
            .mapToObj(i -> i == t.unsubscribeButtonIndex() ? "MARKETING_OPT_OUT" : "").toList();
    var recipients = audience(r);
    String targets = recipients.stream().map(c -> c.jid().value().split("@")[0])
        .collect(Collectors.joining(", "));
    var ids = recipients.stream().map(Conversation::id).toList();
    version = hash(version, ids, targets);
    message += "\n" + (r.list("audience").isEmpty()
        ? r.say("Todos los aptos", "All eligible", "Tots els aptes")
        : r.say("Selección", "Selection", "Selecció")) + " (" + ids.size() + ")\n" + targets;
    if (r.action() == DashboardActions.SEND_CAMPAIGN) {
      var expected = new SendAnnouncementUseCase.Audience(bot.whatsappPhoneNumberId().orElseThrow(),
          recipients.stream().collect(Collectors.toMap(Conversation::id, Conversation::jid)));
      var cmd = new SendAnnouncementUseCase.Command(user, id, name, t.language(), header, body,
          payloads, ids, expected);
      return r.external(r.say("Enviar ahora", "Send now", "Enviar ara") + "\n" + message, version, () -> {
        var result = announcements.run(cmd);
        require(result.sent() == ids.size() && result.totalRecipients() == ids.size());
      });
    }
    var days = EnumSet.noneOf(DayOfWeek.class);
    for (String day : r.list("days")) require(days.add(DayOfWeek.valueOf(day)));
    require(!days.isEmpty());
    var time = r.time("time");
    var draft = new ManageAnnouncementSchedulesUseCase.Draft(r.text("title"), name, t.language(),
        header, body, payloads, ids, days, time.getHour(), time.getMinute(), r.zone(), r.flag("enabled"));
    var locale = Locale.forLanguageTag(r.say("es", "en", "ca"));
    String summary = (schedule == null ? r.say("Programar", "Schedule", "Programar")
        : r.say("Reemplazar programación", "Replace schedule", "Reemplaçar programació")) + previous
        + "\n" + draft.name() + " · " + r.say("Activa", "Enabled", "Activa") + " = " + r.yes("enabled")
        + "\n" + days.stream().map(d -> d.getDisplayName(TextStyle.FULL, locale))
            .collect(Collectors.joining(", ")) + " · " + time + " " + r.zone() + "\n" + message;
    var target = schedule;
    return new Change(summary, version, () -> {
      if (target == null) reads.schedules().create(new ManageAnnouncementSchedulesUseCase.CreateCommand(user, id, draft));
      else reads.schedules().update(new ManageAnnouncementSchedulesUseCase.UpdateCommand(user, id, target, draft));
    });
  }

  private static boolean eligible(Conversation c) {
    return c.kind() == ConversationKind.CUSTOMER && c.channel() == ConversationChannel.WHATSAPP
        && !c.jid().isGroup() && !c.isMarketingOptedOut() && !c.isHidden();
  }

  private List<Conversation> audience(DashboardRequest r) {
    var bot = r.bot();
    var selected = r.list("audience");
    if (selected.isEmpty()) {
      selected = reads.conversations().findByBotId(bot.id()).stream()
          .filter(DashboardCampaigns::eligible).map(c -> c.id().value()).toList();
    }
    require(!selected.isEmpty() && selected.size() == new HashSet<>(selected).size());
    var result = new ArrayList<Conversation>();
    for (String raw : selected.stream().sorted().toList()) {
      reads.conversations().lockCustomerVersion(bot.id(), ConversationId.of(raw)).orElseThrow();
      var conversation = reads.customer(bot, raw);
      require(eligible(conversation));
      result.add(conversation);
    }
    return result;
  }

  private static final Pattern VARIABLE = Pattern.compile("\\{\\{\\s*([1-9][0-9]*)\\s*}}");

  static String render(String source, List<String> values) {
    var matcher = VARIABLE.matcher(Objects.toString(source, ""));
    var used = new HashSet<Integer>();
    String text = matcher.replaceAll(m -> {
      int index = Integer.parseInt(m.group(1)) - 1;
      used.add(index);
      return Matcher.quoteReplacement(values.get(index));
    });
    if (text.contains("{{") || text.contains("}}")) throw new DashboardRequest.NeedsDashboard();
    require(used.size() == values.size());
    return text;
  }

  private Change template(DashboardRequest r, List<MessageTemplateView> matches, String version) {
    var id = r.bot().id();
    var user = r.bot().ownerId();
    String name = r.text("template");
    boolean creating = r.action() == DashboardActions.CREATE_TEMPLATE;
    if (matches.size() > 1) throw new DashboardRequest.NeedsDashboard();
    require(matches.size() == (creating ? 0 : 1));
    var old = creating ? null : matches.getFirst().summary();
    if (r.action() == DashboardActions.DELETE_TEMPLATE) {
      return r.external(r.say("Eliminar plantilla", "Delete template", "Eliminar plantilla")
          + " · " + name + " · " + old.language(), version, () -> remove.delete(user, id, name));
    }
    String language = r.text("language");
    if (!creating) {
      require(language.equals(old.language()));
      if (old.incompletePreview() || !old.quickReplyButtons().isEmpty()
          || !matches.getFirst().buttonActions().isEmpty() || old.otpButton()
          || "AUTHENTICATION".equals(old.category())
          // The card cannot show the picture that a replacement without a file removes.
          || (r.file() == null && matches.getFirst().hasHeaderImage())) throw new DashboardRequest.NeedsDashboard();
    }
    var category = TemplateCategory.valueOf(r.text("category"));
    require(category != TemplateCategory.AUTHENTICATION && (r.file() == null || r.file().image()));
    String header = r.text("header");
    String body = r.text("body");
    String footer = r.text("footer");
    var examples = r.list("examples");
    MessageTemplateComponents.build(body, header, footer, examples, r.file() == null ? null : "image");
    String summary = (creating ? r.say("Crear plantilla", "Create template", "Crear plantilla")
        : r.say("Reemplazar plantilla completa", "Replace entire template", "Reemplaçar plantilla completa"))
        + " · " + name + " · " + language + " · " + category + r.attachment()
        + "\n" + header + "\n" + body + "\n" + footer
        + "\n" + r.say("Ejemplo", "Example", "Exemple") + "\n" + render(body, examples);
    return r.external(summary, version, () -> {
      var file = r.file();
      String key = file == null ? null : upload.upload(new UploadTemplateHeaderImageUseCase.Command(
          user, id, file.bytes(), file.mime())).key();
      if (creating) create.create(new CreateMessageTemplateUseCase.Command(user, id, name, language,
          category, body, header, footer, examples, List.of(), List.of(), key));
      else edit.edit(new EditMessageTemplateUseCase.Command(user, id, old.id(), name, category,
          body, header, footer, examples, List.of(), List.of(), key, false));
    });
  }
}
