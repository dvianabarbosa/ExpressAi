package com.expressai.application.service;

import static com.expressai.application.service.DashboardActions.require;

import com.expressai.application.service.DashboardChanges.Change;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import java.util.Map;
import java.util.function.Function;
import org.springframework.stereotype.Component;

@Component
public record DashboardOperations(DashboardCampaigns campaigns, DashboardCommerce commerce,
    DashboardSettings settings, DashboardInstagram instagram, OwnerFiles files) {

  /** External reads precede the lock. The returned function runs only against the fresh locked bot. */
  Function<Bot, Change> load(Bot start, Conversation thread, DashboardActions action,
      Map<String, Object> args) {
    var templates = campaigns.load(start, action);
    var product = commerce.load(start, action, args);
    return bot -> {
      require(start.updatedAt().equals(bot.updatedAt())
          && start.whatsappBusinessAccountId().equals(bot.whatsappBusinessAccountId())
          && start.whatsappPhoneNumberId().equals(bot.whatsappPhoneNumberId()));
      var file = "last_file".equals(args.get("file")) ? files.last(bot, thread) : null;
      var request = new DashboardRequest(bot, action, args, file);
      Change change = switch (action.area) {
        case "campaigns", "schedules", "templates" -> campaigns.prepare(request, templates);
        case "catalogue", "orders", "documents", "notes", "surveys" -> commerce.prepare(request, product);
        case "instagram" -> instagram.prepare(request);
        default -> settings.prepare(request);
      };
      return new Change(change.summary(), DashboardTools.hash(bot.updatedAt(), bot.capabilities(),
          bot.whatsappBusinessAccountId(), change.version(), file == null ? "" : file.digest()),
          change.effect(), change.external(), change.result(), change.admit());
    };
  }
}
