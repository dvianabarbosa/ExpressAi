package com.expressai.application.service.support;

import static com.expressai.application.service.support.ManagerText.say;

import com.expressai.application.port.out.ManagerLinks.Link;
import com.expressai.application.port.out.WhatsappGateway.ListMessage;
import com.expressai.application.port.out.WhatsappGateway.ListRow;
import com.expressai.application.port.out.WhatsappGateway.ListSection;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class ManagerPicker {
  public static final String PICK = "MANAGER_BOT:";
  public static final String MORE = "MANAGER_MORE:";
  private final OwnerThreadDelivery delivery;

  public ManagerPicker(OwnerThreadDelivery delivery) {
    this.delivery = delivery;
  }

  public static String key(Bot bot) {
    String id = bot.id().value();
    return id.length() <= 180 ? id : "#" + LinkTokens.sha256Hex(id);
  }

  public boolean show(Bot bot, Conversation thread) {
    return delivery.lines().manager(bot, thread).map(link ->
        show(link, delivery.lines().owned(link.userId()), "", false)).orElse(false);
  }

  public boolean show(Link link, List<Bot> bots, String after, boolean voice) {
    var ordered = bots.stream().filter(b -> b.ownerId().equals(link.userId()))
        .sorted(Comparator.comparing(ManagerPicker::key)).toList();
    if (ordered.isEmpty()) return false;
    String lang = ManagerText.language(ordered);
    String label = say(lang, "Asistentes", "Assistants", "Assistents");
    String prompt = voice ? say(lang, "Elige y vuelve a enviar el audio.",
        "Choose and resend the voice note.", "Tria i torna a enviar l’àudio.")
        : say(lang, "Elige un asistente.", "Choose an assistant.", "Tria un assistent.");
    int start = 0;
    while (start < ordered.size() && key(ordered.get(start)).compareTo(after) <= 0) start++;
    if (start == ordered.size()) start = 0;
    int end = ordered.size() - start > 10 ? start + 9 : ordered.size();
    List<ListRow> rows = new ArrayList<>();
    for (int i = start; i < end; i++) {
      Bot bot = ordered.get(i);
      String name = OwnerLines.name(bot);
      String id = key(bot);
      String detail = "#" + (i + 1) + " · " + id.substring(Math.max(0, id.length() - 8))
          + " · " + name;
      rows.add(new ListRow(PICK + id, OwnerLines.clip(name, 24), OwnerLines.clip(detail, 72)));
    }
    if (end < ordered.size()) {
      rows.add(new ListRow(MORE + key(ordered.get(end - 1)),
          say(lang, "Más", "More", "Més"), null));
    }
    delivery.list(link, new ListMessage(null, prompt, null, label,
        List.of(new ListSection(label, rows))));
    return true;
  }
}
