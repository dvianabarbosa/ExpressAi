package com.expressai.application.service;

import static com.expressai.application.service.DashboardActions.require;

import com.expressai.application.service.DashboardChanges.Change;
import com.expressai.application.service.support.ManagerText;
import com.expressai.domain.entity.Bot;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

/** Only normalized catalogue fields. The file is resolved anew on each preparation. */
record DashboardRequest(Bot bot, DashboardActions action, Map<String, Object> args,
    OwnerFiles.Upload file) {
  static final class NeedsDashboard extends RuntimeException {}

  String text(String key) { return (String) args.get(key); }
  boolean flag(String key) { return (boolean) args.get(key); }
  int number(String key) { return Integer.parseInt(text(key)); }
  String zone() { return ZoneId.of(text("timezone")).getId(); }

  LocalTime time(String key) {
    require(text(key).matches("[0-9]{2}:[0-9]{2}"));
    return LocalTime.parse(text(key));
  }

  List<String> list(String key) {
    return ((List<?>) args.get(key)).stream().map(String.class::cast).toList();
  }

  String say(String es, String en, String va) {
    return ManagerText.say(bot.language(), es, en, va);
  }

  String yes(String field) {
    return flag(field) ? say("sí", "yes", "sí") : "no";
  }

  Change external(String summary, String version, Runnable effect) {
    return new Change(summary, version, effect, true, "");
  }

  String attachment() {
    return file == null ? "" : "\n" + file.description();
  }
}
