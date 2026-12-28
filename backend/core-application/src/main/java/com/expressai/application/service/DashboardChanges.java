package com.expressai.application.service;

import static com.expressai.application.service.DashboardActions.require;

import com.expressai.application.port.in.BotContactsUseCase;
import com.expressai.application.port.in.ClearBotConversationsUseCase;
import com.expressai.application.port.in.DismissSupervisionUseCase;
import com.expressai.application.port.in.FetchConversationMediaUseCase;
import com.expressai.application.port.in.FetchConversationMediaUseCase.MediaContent;
import com.expressai.application.port.in.HideConversationUseCase;
import com.expressai.application.port.in.ManageApiKeysUseCase;
import com.expressai.application.port.in.RecordCustomerPurchaseUseCase;
import com.expressai.application.port.in.ReplaceCustomerMemoryUseCase;
import com.expressai.application.port.in.ResetConversationContextUseCase;
import com.expressai.application.port.in.SendConversationMediaUseCase;
import com.expressai.application.port.in.SendConversationReplyUseCase;
import com.expressai.application.port.in.UpdateConversationDisplayPhoneUseCase;
import com.expressai.application.port.in.UpdateConversationMarketingOptOutUseCase;
import com.expressai.application.port.out.BotContactRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.service.support.ManagerText;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.valuetype.E164Phone;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Preparing a change binds the displayed values and the actual command to one snapshot. */
@Component
public record DashboardChanges(
    DashboardReads reads,
    BotContactRepository directory,
    BotContactsUseCase contacts,
    ConversationRepository conversations,
    FetchConversationMediaUseCase fetch,
    SendConversationMediaUseCase media,
    SendConversationReplyUseCase replies,
    UpdateConversationDisplayPhoneUseCase labels,
    UpdateConversationMarketingOptOutUseCase marketing,
    RecordCustomerPurchaseUseCase purchases,
    ResetConversationContextUseCase reset,
    ReplaceCustomerMemoryUseCase memory,
    DismissSupervisionUseCase dismiss,
    HideConversationUseCase hide,
    ClearBotConversationsUseCase clear,
    ManageApiKeysUseCase keys) {

  record Change(String summary, String version, Runnable effect, boolean external, String result,
      Runnable admit) {
    Change(String summary, String version, Runnable effect, boolean external, String result) {
      this(summary, version, effect, external, result, () -> {});
    }

    void apply() {
      effect.run();
    }

    Change(String summary, String version, Runnable run) {
      this(summary, version, run, false, "");
    }
  }

  private static String say(Bot bot, String es, String en, String va) {
    return ManagerText.say(bot.language(), es, en, va);
  }

  private static String toggle(Bot bot, boolean value) {
    return value ? say(bot, "sí", "yes", "sí") : "no";
  }

  /** Only the object store read happens here. Both preparations check the message again. */
  MediaContent download(Bot bot, Map<String, Object> args) {
    var c = reads.customer(bot, (String) args.get("conversation_id"));
    var message = attachment(c, args);
    return fetch.fetch(new FetchConversationMediaUseCase.Command(bot.ownerId(), c.id(), message.id()))
        .orElseThrow();
  }

  private Message attachment(Conversation c, Map<String, Object> args) {
    require(c.channel() == ConversationChannel.WHATSAPP);
    var id = MessageId.of((String) args.get("message_id"));
    return conversations.findMessage(c.id(), id)
        .filter(m -> m.id().equals(id) && m.conversationId().equals(c.id())
            && m.mediaStorageKey().isPresent()).orElseThrow();
  }

  Change prepare(Bot bot, DashboardActions action, Map<String, Object> args, MediaContent file) {
    var user = bot.ownerId();
    var id = bot.id();
    if (args.containsKey("phone")) return contact(bot, action, args);
    if (action == DashboardActions.PHONE_SYNC) {
      boolean enabled = (boolean) args.get("enabled");
      require(!enabled || (bot.isCoexistence() && bot.whatsappPhoneNumberId().isPresent()));
      String summary = say(bot, "Sincronizar contactos del teléfono", "Sync phone contacts",
          "Sincronitzar contactes del telèfon") + " = " + toggle(bot, enabled)
          + " · " + bot.whatsappNumber().orElse("-");
      return new Change(summary, bot.phoneContactsSync() + "/" + bot.isCoexistence(), () -> {
        var result = contacts.setPhoneSync(user, id, enabled);
        require(result.enabled() == enabled && (!enabled || result.syncRequested()));
      }, enabled, "");
    }
    if (action == DashboardActions.CLEAR_CONVERSATIONS) {
      var versions = conversations.lockCustomerVersions(id);
      require(!versions.isEmpty());
      String summary = say(bot,
          "Borrar permanentemente todas las conversaciones de clientes, incluidos mensajes, pedidos, pagos y citas vinculados",
          "Permanently delete all customer conversations including linked messages, orders, payments and appointments",
          "Esborrar permanentment totes les converses de clients, inclosos missatges, comandes, pagaments i cites vinculats")
          + " (" + versions.size() + ").\n"
          + say(bot, "Antes de aprobar, escribe", "Before approving, type", "Abans d’aprovar, escriu")
          + " /clear " + bot.name();
      return new Change(summary, String.join("\n", versions), () ->
          clear.clearCustomers(new ClearBotConversationsUseCase.Command(user, id), versions));
    }
    if (action == DashboardActions.API_KEY_NAMES) {
      var names = keys.list(user, id).stream().map(k -> {
        require(id.equals(k.botId()));
        return k.name();
      }).sorted().toList();
      String summary = say(bot, "Mostrar aquí solo los nombres de las claves API",
          "Show only API key names here", "Mostrar ací només els noms de les claus API")
          + " (" + names.size() + ")";
      return new Change(summary, names.stream().map(n -> n.length() + ":" + n)
          .collect(Collectors.joining()), () -> {}, false,
          DashboardReads.untrusted(String.join("\n", names)));
    }
    var target = ConversationId.of((String) args.get("conversation_id"));
    String rowVersion = conversations.lockCustomerVersion(id, target).orElseThrow();
    var c = reads.customer(bot, target.value());
    String recipient = c.channel() == ConversationChannel.WEB ? target.value() : c.jid().value();
    String to = c.channel() + " · " + recipient + " [" + target.value() + "]\n";
    String version = rowVersion + "/" + c.jid().value() + "/" + c.displayPhone();
    String send = to + say(bot, "Enviar a 1 destinatario y pausar al asistente",
        "Send to 1 recipient and pause the assistant", "Enviar a 1 destinatari i pausar l’assistent");
    return switch (action) {
      case REPLY -> {
        require(c.channel() != ConversationChannel.WHATSAPP || bot.whatsappPhoneNumberId().isPresent());
        require(c.channel() != ConversationChannel.INSTAGRAM || bot.isInstagramConnected());
        String text = (String) args.get("text");
        require(c.channel() != ConversationChannel.WEB || text.equals(text.strip()));
        var command = new SendConversationReplyUseCase.Command(user, target, text, id);
        yield new Change(send + "\n" + text, version, () -> replies.send(command), true, "");
      }
      case SEND_MEDIA -> {
        require(bot.whatsappPhoneNumberId().isPresent());
        var m = attachment(c, args);
        var command = new SendConversationMediaUseCase.Command(user, target, file.bytes(),
            file.mimeType(), file.filename(), (String) args.get("caption"), id);
        SendConversationMediaService.validate(command);
        String summary = send + "\n" + command.filename() + " (" + command.mimeType()
            + ", " + file.bytes().length + " bytes) [" + m.id().value() + "]\n" + command.caption();
        yield new Change(summary, version + digest(file.bytes()), () -> media.send(command), true, "");
      }
      case LABEL -> {
        String label = (String) args.get("label");
        yield new Change(to + say(bot, "Etiqueta", "Label", "Etiqueta") + " = «" + label + "»",
            version, () -> labels.update(new UpdateConversationDisplayPhoneUseCase.Command(
                user, target, label)));
      }
      case MARKETING_OPT_OUT -> {
        boolean optOut = (boolean) args.get("opt_out");
        yield new Change(to + say(bot, "Excluir de marketing", "Opt out of marketing",
            "Excloure de màrqueting") + " = " + toggle(bot, optOut), version,
            () -> marketing.update(new UpdateConversationMarketingOptOutUseCase.Command(
                user, target, optOut)));
      }
      case DELIVERED -> new Change(to + say(bot, "Marcar entregado y reiniciar contexto",
          "Mark delivered and reset context", "Marcar entregat i reiniciar context")
          + " · " + c.completedOrderCount() + " → " + (c.completedOrderCount() + 1), version,
          () -> purchases.record(new RecordCustomerPurchaseUseCase.Command(user, target)));
      case RESET_CONTEXT -> new Change(to + say(bot,
          "Reiniciar contexto y borrar memoria y nota del supervisor",
          "Reset context and clear memory and supervisor note",
          "Reiniciar context i esborrar memòria i nota del supervisor"), version,
          () -> reset.reset(new ResetConversationContextUseCase.Command(user, target)));
      case REPLACE_MEMORY -> {
        var entries = ((List<?>) args.get("facts")).stream().map(item -> {
          var fact = (Map<?, ?>) item;
          return new ReplaceCustomerMemoryUseCase.Entry(
              (String) fact.get("key"), (String) fact.get("value"));
        }).toList();
        String summary = to + say(bot, "Reemplazar toda la memoria", "Replace all memory",
            "Reemplaçar tota la memòria") + " (" + entries.size() + ")\n"
            + entries.stream().map(e -> e.key() + " = " + e.value()).collect(Collectors.joining("\n"));
        yield new Change(summary, version, () -> memory.replace(
            new ReplaceCustomerMemoryUseCase.Command(user, target, entries)));
      }
      case CLEAR_NOTE -> new Change(to + say(bot, "Borrar nota", "Clear note", "Esborrar nota")
          + "\n" + oneLine(c.supervisorNote().orElseThrow()), version, () -> dismiss.clearNote(user, target));
      case CLEAR_FLAG -> new Change(to + say(bot, "Quitar marca", "Clear flag", "Llevar marca")
          + "\n" + oneLine(c.flagReason().orElseThrow()), version, () -> dismiss.clearFlag(user, target));
      case HIDE_CONVERSATION -> new Change(to + say(bot, "Ocultar conversación hasta el próximo mensaje",
          "Hide conversation until next message", "Ocultar conversa fins al pròxim missatge"),
          version, () -> hide.hide(new HideConversationUseCase.Command(user, target)));
      default -> throw new IllegalArgumentException();
    };
  }

  /** Others wrote this text: it must not look like another line of the card. */
  static String oneLine(String text) {
    return "«" + text.replaceAll("[\\p{Cntrl}\\p{Zl}\\p{Zp}]+", " ").strip() + "»";
  }

  private Change contact(Bot bot, DashboardActions action, Map<String, Object> args) {
    var id = bot.id();
    var user = bot.ownerId();
    String phone = (String) args.get("phone");
    String name = (String) args.get("name");
    var number = E164Phone.of(phone);
    var current = directory.findForUpdate(id, number);
    var jid = BotContactsService.jidOf(number);
    require(bot.adminPhone().filter(p -> phone.equals("+" + p)).isEmpty());
    conversations.findByBotIdAndJid(id, jid).ifPresent(c -> require(c.botId().equals(id)
        && c.jid().equals(jid) && !c.isOwnerAdmin() && c.channel() == ConversationChannel.WHATSAPP));
    if (action == DashboardActions.ADD_CONTACT) {
      require(current.isEmpty());
      return new Change(say(bot, "Añadir contacto silenciado", "Add muted contact",
          "Afegir contacte silenciat") + " · " + phone + " · " + name, "",
          () -> contacts.add(user, id, phone, name));
    }
    var row = current.filter(c -> id.equals(c.botId()) && number.equals(c.phone())).orElseThrow();
    String target = phone + " · " + oneLine(row.nameOptional().orElse("")) + "\n";
    String version = row.toString();
    return switch (action) {
      case RENAME_CONTACT -> new Change(target + say(bot, "Cambiar nombre a", "Rename to",
          "Canviar el nom a") + " " + name, version,
          () -> contacts.update(user, id, phone, null, name));
      case MUTE_CONTACT -> {
        boolean muted = (boolean) args.get("muted");
        yield new Change(target + say(bot, "Silenciar", "Mute", "Silenciar") + " = "
            + toggle(bot, muted), version, () -> contacts.update(user, id, phone, muted, null));
      }
      case DELETE_CONTACT -> new Change(target + say(bot, "Eliminar contacto y quitar silencio",
          "Delete contact and remove contact mute", "Eliminar contacte i llevar silenci"),
          version, () -> contacts.delete(user, id, phone));
      default -> throw new IllegalArgumentException();
    };
  }

  static String digest(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException(impossible);
    }
  }
}
