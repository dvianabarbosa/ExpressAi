package com.expressai.application.service;

import static com.expressai.application.service.DashboardActions.require;

import com.expressai.application.plan.PlanResolver;
import com.expressai.application.port.in.AssignReferralCodeUseCase;
import com.expressai.application.port.in.ConfigureDailyReminderUseCase;
import com.expressai.application.port.in.ConfigureInboundRelayUseCase;
import com.expressai.application.port.in.ConfigureOperatingHoursUseCase;
import com.expressai.application.port.in.ConfigureOrderCutoffUseCase;
import com.expressai.application.port.in.ConfigureReferralCampaignUseCase;
import com.expressai.application.port.in.ConfigureVoiceCallsUseCase;
import com.expressai.application.port.in.CreateBotUseCase;
import com.expressai.application.port.in.DeleteBotUseCase;
import com.expressai.application.port.in.DisconnectInstagramUseCase;
import com.expressai.application.port.in.DisconnectWhatsappNumberUseCase;
import com.expressai.application.port.in.ManageApiKeysUseCase;
import com.expressai.application.port.in.OwnerThreadUseCase;
import com.expressai.application.port.in.ProvisionVoicemailUseCase;
import com.expressai.application.port.in.RefreshWebsiteKnowledgeUseCase;
import com.expressai.application.port.in.SendReferralKitUseCase;
import com.expressai.application.port.in.SyncBotAvatarUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.DashboardLocks;
import com.expressai.application.port.out.DashboardLocks.Target;
import com.expressai.application.port.out.IntegrationRepository;
import com.expressai.application.product.ProductFlavorPolicy;
import com.expressai.application.service.DashboardChanges.Change;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.domain.enums.IntegrationType;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.valuetype.DayHours;
import com.expressai.domain.valuetype.ReferralCampaignSettings;
import com.expressai.domain.valuetype.VoiceCallSettings;
import com.expressai.domain.valuetype.VoicemailAnnouncement;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.format.TextStyle;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public record DashboardSettings(
    DashboardLocks locks, DashboardReads reads, BotRepository bots, PlanResolver plans,
    ProductFlavorPolicy flavor, CreateBotUseCase create, DeleteBotUseCase delete,
    ConfigureOperatingHoursUseCase hours, ConfigureOrderCutoffUseCase cutoff,
    ConfigureDailyReminderUseCase reminders, ConfigureReferralCampaignUseCase referrals,
    AssignReferralCodeUseCase codes, SendReferralKitUseCase kits, ConfigureVoiceCallsUseCase calls,
    ProvisionVoicemailUseCase voicemail, RefreshWebsiteKnowledgeUseCase website,
    ConfigureInboundRelayUseCase relay, SyncBotAvatarUseCase avatars, OwnerThreadUseCase emails,
    ManageApiKeysUseCase keys, IntegrationRepository integrations,
    DisconnectInstagramUseCase instagram, DisconnectWhatsappNumberUseCase whatsapp) {

  Change prepare(DashboardRequest r) {
    Bot b = r.bot();
    var user = b.ownerId();
    var id = b.id();
    return switch (r.action()) {
      case CREATE_ASSISTANT -> {
        locks.lockOwner(user);
        var plan = plans.effectivePlan(user);
        var owned = bots.findByOwner(user);
        require(plan.unlimitedBots() || owned.size() < plan.maxBots());
        String name = r.text("title");
        require(owned.stream().allMatch(o -> user.equals(o.ownerId())));
        require(!flavor.botIdentityLocked() && owned.stream().noneMatch(o -> o.name().equalsIgnoreCase(name)));
        var cmd = new CreateBotUseCase.DraftCommand(user, name, r.text("instructions"), null);
        yield new Change(r.say("Crear asistente sin número", "Create assistant without a number",
            "Crear assistent sense número") + " · " + name + "\n" + cmd.personality(),
            Integer.toString(owned.size()), () -> create.createDraft(cmd));
      }
      case DELETE_ASSISTANT -> new Change(r.say(
          "Eliminar definitivamente este asistente, sus conversaciones, ajustes y propuestas. Antes de aprobar, escribe",
          "Permanently delete this assistant, its conversations, settings and proposals. Before approving, type",
          "Eliminar definitivament este assistent, les converses, configuració i propostes. Abans d’aprovar, escriu")
          + " /clear " + b.name() + "\n[" + id.value() + "]", id.value(), () -> delete.delete(new DeleteBotUseCase.Command(user, id)));
      case OPERATING_HOURS -> {
        var schedule = b.operatingHours();
        var day = DayOfWeek.valueOf(r.text("day"));
        if ("closed".equals(r.text("open"))) {
          require("closed".equals(r.text("close")));
          schedule.remove(day);
        } else {
          var old = schedule.get(day);
          schedule.put(day, new DayHours("keep".equals(r.text("open")) ? old.open() : r.time("open"),
              "keep".equals(r.text("close")) ? old.close() : r.time("close")));
        }
        require(!r.flag("enabled") || !schedule.isEmpty());
        StringBuilder summary = new StringBuilder(r.say("Horario", "Opening hours", "Horari"))
            .append(" · ").append(r.yes("enabled")).append(" · ").append(r.zone());
        for (var weekday : DayOfWeek.values()) {
          var h = schedule.get(weekday);
          summary.append("\n").append(weekday.getDisplayName(TextStyle.FULL,
              Locale.forLanguageTag(r.say("es", "en", "ca")))).append(" · ")
              .append(h == null ? r.say("cerrado", "closed", "tancat") : h.open() + "–" + h.close());
        }
        yield new Change(summary.toString(), b.operatingHours().toString(),
            () -> hours.configure(new ConfigureOperatingHoursUseCase.Command(user, id,
                r.flag("enabled"), r.zone(), schedule)));
      }
      case ORDER_CUTOFF -> {
        var at = r.time("time");
        yield new Change(r.say("Cierre de pedidos", "Order cutoff", "Tancament de comandes")
            + " · " + r.yes("enabled") + " · " + at + " " + r.zone(), "",
            () -> cutoff.configure(new ConfigureOrderCutoffUseCase.Command(user, id,
                r.flag("enabled"), at.getHour(), at.getMinute(), r.zone())));
      }
      case DAILY_REMINDER -> {
        var cmd = new ConfigureDailyReminderUseCase.Command(user, id, r.flag("enabled"), r.zone(),
            r.text("instruction"), b.dailyReminderTemplateName().orElse(null),
            b.dailyReminderTemplateLanguage().orElse(null), b.dailyReminderTemplateParams(),
            b.dailyReminderFeedUrl().orElse(null), b.dailyReminderWeeklyValues(),
            b.dailyReminderDateOverrides(), b.dailyReminderWeeklyPriceMinor(),
            b.dailyReminderDatePriceOverrides());
        var subscribers = reads.conversations().findOptedInForDailyReminder(id).stream()
            .filter(c -> id.equals(c.botId()) && !c.isOwnerAdmin())
            .map(c -> c.id().value()).sorted().toList();
        yield new Change(r.say("Recordatorio diario", "Daily reminder", "Recordatori diari")
            + " · " + r.yes("enabled") + " · " + r.zone() + " · " + subscribers.size()
            + r.say(" suscriptores actuales", " current subscribers", " subscriptors actuals")
            + "\n" + cmd.instruction(), DashboardTools.hash(subscribers), () -> reminders.configure(cmd));
      }
      case REFERRAL_CAMPAIGN -> {
        require(b.hasCapability(Bot.CAPABILITY_REFERRAL));
        var old = b.referralCampaign();
        var settings = new ReferralCampaignSettings(r.flag("enabled"), r.number("discount"),
            r.number("reward"), r.number("monthly_cap"), r.number("daily_limit"),
            old.referrerRewardTemplate(), old.reminderMilestoneEnabled(), old.reminderMilestoneSize(),
            old.milestoneRewardLabel(), old.milestoneRequiredPhonePrefix(), old.milestoneRewardTemplate());
        yield new Change(r.say("Referidos", "Referrals", "Referits") + " · " + r.yes("enabled")
            + "\n" + r.say("Descuento", "Discount", "Descompte") + " " + settings.refereeDiscountPercent()
            + "% · " + r.say("Recompensa", "Reward", "Recompensa") + " " + settings.referrerRewardPercent()
            + "% · " + settings.referrerRewardCapPerMonth() + r.say("/mes", "/month", "/mes")
            + " · " + settings.maxNewReferralsPerDay() + r.say("/día", "/day", "/dia"),
            old.toString(), () -> referrals.configure(new ConfigureReferralCampaignUseCase.Command(user, id, settings)));
      }
      case REFERRAL_CODE, SEND_REFERRAL_KIT -> referral(r);
      case VOICE_CALLS -> {
        var old = b.voiceCalls().orElse(new VoiceCallSettings(false, null, null, Set.of(),
            LocalTime.MIDNIGHT, LocalTime.MAX));
        var settings = new VoiceCallSettings(r.flag("enabled"), r.text("greeting"), old.transferNumber(),
            old.transferDays(), old.transferFrom(), old.transferTo());
        require(b.hasCapability(Bot.CAPABILITY_VOICE_CALLS));
        String script = settings.enabled()
            ? VoicemailAnnouncement.render(b.language(), b.name(), settings.greetingName()) : "";
        yield r.external(r.say("Llamadas", "Calls", "Telefonades") + " · " + r.yes("enabled")
            + " · " + settings.greetingName() + "\n" + script, "",
            () -> calls.configure(new ConfigureVoiceCallsUseCase.Command(user, id, settings)));
      }
      case REAPPLY_VOICEMAIL -> {
        require(b.hasCapability(Bot.CAPABILITY_VOICE_CALLS)
            && b.voiceCalls().orElseThrow().enabled() && b.isWhatsappConnected());
        yield r.external(r.say("Volver a activar buzón", "Reapply voicemail", "Reactivar bústia")
            + " · " + b.whatsappNumber().orElseThrow() + "\n" + b.voicemailScript(), "",
            () -> voicemail.reapply(user, id));
      }
      case REFRESH_WEBSITE -> {
        String url = b.businessProfile().website();
        require(url != null && !url.isBlank());
        yield r.external(r.say("Actualizar web", "Refresh website knowledge", "Actualitzar web")
            + " · " + url, "", () -> website.refresh(user, id));
      }
      case INBOUND_RELAY -> new Change(r.say("Solo retransmitir, sin responder",
          "Relay only, no assistant replies", "Només retransmetre, sense respondre") + " · "
          + r.yes("enabled"), "", () -> relay.setRelayOnly(user, id, r.flag("enabled")));
      case OWNER_EMAILS -> new Change(r.say("Correo de resumen", "Brief email", "Correu de resum")
          + " · " + r.yes("brief") + "\n" + r.say("Urgente", "Urgent", "Urgent") + " · " + r.yes("urgent"),
          "", () -> emails.chooseEmails(user, id, r.flag("brief"), r.flag("urgent")));
      case IMPORT_AVATAR, PUSH_AVATAR -> {
        var cmd = new SyncBotAvatarUseCase.Command(user, id);
        boolean push = r.action() == DashboardActions.PUSH_AVATAR;
        require(b.whatsappPhoneNumberId().isPresent() && (!push || !b.isCoexistence()));
        String picture = push ? " #" + DashboardTools.hash(b.avatarUrl().orElseThrow()).substring(0, 12) : "";
        yield r.external((push ? r.say("Publicar avatar en", "Push avatar to", "Publicar avatar en")
            : r.say("Importar foto de", "Import profile picture from", "Importar foto de"))
            + " WhatsApp · " + b.whatsappNumber().orElseThrow() + picture, DashboardTools.hash(b.avatarUrl()),
            () -> { if (push) avatars.pushToWhatsapp(cmd); else avatars.importFromWhatsapp(cmd); });
      }
      case DISCONNECT_INSTAGRAM -> new Change(r.say("Desconectar", "Disconnect", "Desconnectar")
          + " Instagram · @" + b.instagramUsername().orElseThrow(), b.instagramUserId().orElseThrow(),
          () -> instagram.disconnect(new DisconnectInstagramUseCase.Command(user, id)));
      case DISCONNECT_WHATSAPP -> r.external(r.say("Desconectar", "Disconnect", "Desconnectar")
          + " WhatsApp · " + b.whatsappNumber().orElseThrow(), b.whatsappPhoneNumberId().orElseThrow(),
          () -> whatsapp.disconnect(new DisconnectWhatsappNumberUseCase.Command(user, id)));
      case DISCONNECT_INTEGRATION, DISABLE_IMAP -> {
        boolean imap = r.action() == DashboardActions.DISABLE_IMAP;
        var type = imap ? IntegrationType.SMTP : IntegrationType.valueOf(r.text("integration"));
        var item = integrations.findByBotIdAndType(id, type).filter(i -> id.equals(i.botId())
            && i.type() == type && i.isEnabled() && (!imap || i.imapEndpoint().isPresent())).orElseThrow();
        String version = locks.version(id, Target.INTEGRATION, item.id().value());
        yield new Change(r.say("Desconectar", "Disconnect", "Desconnectar") + " · "
            + (imap ? "IMAP" : type), version, () -> {
              if (imap) item.disableImap(); else item.disconnect();
              integrations.save(item);
            });
      }
      case REVOKE_KEY -> {
        var matches = keys.list(user, id).stream().filter(k -> k.botId().equals(id)
            && k.isActive() && k.name().equals(r.text("key_name"))).toList();
        require(matches.size() == 1);
        var key = matches.getFirst();
        String version = locks.version(id, Target.KEY, key.id().value());
        yield new Change(r.say("Revocar clave API", "Revoke API key", "Revocar clau API")
            + " · " + key.name(), DashboardTools.hash(key.id(), version), () -> keys.revoke(user, id, key.id()));
      }
      default -> throw new IllegalArgumentException();
    };
  }

  private Change referral(DashboardRequest r) {
    var b = r.bot();
    var id = ConversationId.of(r.text("conversation_id"));
    var version = reads.conversations().lockCustomerVersion(b.id(), id).orElseThrow();
    var c = reads.customer(b, id.value());
    String target = c.jid().value() + " [" + id.value() + "]\n";
    if (r.action() == DashboardActions.REFERRAL_CODE) {
      String code = r.text("code").toUpperCase(Locale.ROOT);
      require(code.isEmpty() || code.matches("[A-Z0-9]{3,32}"));
      return new Change(target + r.say("Código de referido", "Referral code", "Codi de referit")
          + " = «" + code + "»", version,
          () -> codes.assign(new AssignReferralCodeUseCase.Command(b.ownerId(), id, code)));
    }
    require(c.channel() == ConversationChannel.WHATSAPP && !c.isBotPaused() && !c.isHidden()
        && !c.isMarketingOptedOut() && c.withinServiceWindow(reads.clock().now())
        && b.referralCampaign().enabled() && b.whatsappPhoneNumberId().isPresent());
    String text = SendReferralKitService.render(b, b.whatsappNumber().orElseThrow(), c.referralCode().orElseThrow());
    return r.external(target + r.say("Enviar a 1 destinatario", "Send to 1 recipient", "Enviar a 1 destinatari")
        + "\n" + text, version, () -> require(kits.send(new SendReferralKitUseCase.Command(
            b.ownerId(), id, b.id(), b.whatsappPhoneNumberId().orElseThrow(), c.jid(), text)) == SendReferralKitUseCase.Result.SENT));
  }
}
