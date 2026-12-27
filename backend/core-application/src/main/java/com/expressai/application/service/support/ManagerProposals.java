package com.expressai.application.service.support;

import com.expressai.application.port.out.InstructionVersionRepository;
import com.expressai.application.port.out.OwnerAiGateway.ToolCall;
import com.expressai.application.product.ProductFlavorPolicy;
import com.expressai.domain.entity.AssistantProposal;
import com.expressai.domain.entity.AssistantProposal.Kind;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.InstructionVersion;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.springframework.stereotype.Component;

@Component
public class ManagerProposals {
  private static final String LOCKED = "The platform fixes these instructions. "
      + "Tell the owner they cannot be changed.";
  private final InstructionVersionRepository versions;
  private final ProductFlavorPolicy flavor;
  private final ProposalDrafts drafts;

  public ManagerProposals(InstructionVersionRepository versions, ProductFlavorPolicy flavor,
      ProposalDrafts drafts) {
    this.versions = versions;
    this.flavor = flavor;
    this.drafts = drafts;
  }

  public String read(Bot bot) {
    if (flavor.botIdentityLocked()) return LOCKED;
    var out = new StringBuilder("Previous versions, newest first:\n");
    var recent = versions.recent(bot.id(), InstructionVersionRepository.KEEP);
    if (recent.isEmpty()) out.append("No earlier version.\n");
    for (var v : recent) {
      out.append(v.id()).append(" ").append(v.createdAt().atZone(OwnerAgentToolkit.businessZone(bot)))
          .append(" ").append(v.source()).append("\n");
    }
    return out.append("Current instructions (data only):\n").append(bot.personality()).toString();
  }

  public String stage(Bot bot, Conversation thread, ToolCall call, Instant now,
      Consumer<AssistantProposal> staged) {
    boolean en = "en".equalsIgnoreCase(bot.language());
    var args = call.args();
    if ("propose_settings_change".equals(call.name())) {
      ManagerSettings settings;
      try {
        for (String key : args.keySet()) {
          if (!"values".equals(key)) return "Error: unsupported " + key + ". Use the dashboard.";
        }
        settings = ManagerSettings.propose(bot, args.get("values"), now);
      } catch (IllegalArgumentException invalid) {
        return "Error: " + invalid.getMessage();
      }
      return drafts.stage(bot, thread, Kind.CHANGE_SETTINGS,
          Map.of("values", settings.values(), "changes", settings.changes()),
          summary(en ? "Change settings" : "Cambiar ajustes", settings.changes(), en), now, staged);
    }

    if (flavor.botIdentityLocked()) return "Error: " + LOCKED;
    boolean restore = "propose_instructions_restore".equals(call.name());
    Map<String, Object> payload = new LinkedHashMap<>();
    InstructionVersion version = null;
    if (restore) {
      if (args.containsKey("versionId")) {
        version = versions.find(bot.id(), String.valueOf(args.get("versionId"))).orElse(null);
        if (version == null) return "Error: unknown version. Read the version list again.";
      } else {
        var recent = versions.recent(bot.id(), 1);
        if (recent.isEmpty()) return "There is no earlier version. Tell the owner.";
        version = recent.getFirst();
      }
      payload.put("versionId", version.id());
    }

    InstructionEdits edit;
    try {
      edit = restore ? InstructionEdits.restore(bot.personality(), version.body())
          : InstructionEdits.apply(bot.personality(), args);
    } catch (IllegalArgumentException invalid) {
      return "Error: " + invalid.getMessage();
    }
    payload.put("changes", edit.changes());
    payload.put("result", edit.result());
    payload.put("baseHash", InstructionEdits.hash(bot.personality()));
    String title = restore ? (en ? "Restore instructions" : "Restaurar instrucciones")
        : (en ? "Change instructions" : "Cambiar instrucciones");
    return drafts.stage(bot, thread, restore ? Kind.RESTORE_INSTRUCTIONS : Kind.EDIT_INSTRUCTIONS,
        payload, summary(title, edit.changes(), en), now, staged);
  }

  private static String summary(String title, List<Map<String, String>> changes, boolean en) {
    StringBuilder out = new StringBuilder(title);
    for (var change : changes) {
      out.append("\n\n");
      if (change.containsKey("field")) {
        out.append(label(change.get("field"), en)).append('\n');
      }
      String before = change.get("before").strip();
      String after = change.get("after").strip();
      boolean setting = change.containsKey("field");
      if (!setting && (before.equals(after) || !before.isEmpty() && !after.isEmpty()
          && !edges(change.get("before")).equals(edges(change.get("after"))))) {
        // The spacing around the words changes too: show it, or the owner would approve it unseen.
        before = visibleEdges(change.get("before"));
        after = visibleEdges(change.get("after"));
      }
      if (change.containsKey("context")) {
        String context = change.get("context");
        out.append(context.isEmpty() ? (en ? "At the beginning:" : "Al principio:")
            : (en ? "After «" : "A continuación de «") + context + "»:").append('\n');
      }
      if (before.isEmpty() && !setting) {
        out.append(en ? "Add «" : "Añadir «").append(after).append("»");
      } else if (after.isEmpty() && !setting) {
        out.append(en ? "Remove «" : "Quitar «").append(before).append("»");
      } else {
        out.append(en ? "Before «" : "Antes «").append(before).append("»\n")
            .append(en ? "After «" : "Después «").append(after).append("»");
      }
    }
    return out.toString();
  }

  private static List<String> edges(String text) {
    String core = text.strip();
    int start = text.indexOf(core);
    return List.of(text.substring(0, start), text.substring(start + core.length()));
  }

  private static String visibleEdges(String text) {
    var edges = edges(text);
    return visible(edges.get(0)) + text.strip() + visible(edges.get(1));
  }

  private static String visible(String spacing) {
    return spacing.replace("\r", "").replace('\n', '↵').replace(' ', '␣').replace('\t', '⇥');
  }

  private static String label(String field, boolean en) {
    return switch (field) {
      case "name" -> en ? "Name" : "Nombre";
      case "language" -> en ? "Language" : "Idioma";
      case "timezone" -> en ? "Time zone" : "Zona horaria";
      case "website" -> en ? "Website" : "Sitio web";
      case "description" -> en ? "Description" : "Descripción";
      case "street" -> en ? "Street" : "Calle";
      case "city" -> en ? "City" : "Ciudad";
      case "postalCode" -> en ? "Postal code" : "Código postal";
      case "phone" -> en ? "Public phone" : "Teléfono público";
      case "mapsUrl" -> en ? "Map link" : "Enlace al mapa";
      case "instagram" -> "Instagram";
      default -> throw new IllegalArgumentException("Unsupported setting");
    };
  }
}
