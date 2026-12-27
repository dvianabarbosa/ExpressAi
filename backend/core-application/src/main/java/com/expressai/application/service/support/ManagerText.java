package com.expressai.application.service.support;

import com.expressai.domain.entity.Bot;
import java.util.List;

public final class ManagerText {
  private ManagerText() {}

  public static String language(List<Bot> bots) {
    return bots.isEmpty() ? "es" : bots.get(0).language();
  }

  public static String say(String language, String es, String en, String va) {
    if ("va".equalsIgnoreCase(language)) return va;
    return "en".equalsIgnoreCase(language) ? en : es;
  }
}
