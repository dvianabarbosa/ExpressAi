package com.expressai.application.port.out;

import java.time.Instant;
import java.util.List;

/** The owners who had an AI provider key stored when keys were removed ({@code
 *  ai_key_removal_notices}, spec credential-storage). Holds no secret: only who had a key, for
 *  which providers, and whether the "revoke it" email went out. */
public interface AiKeyRemovalNotices {

  /** One owner still to be told. {@code providers} are the provider names, e.g.
   *  {@code ANTHROPIC, OPENAI}. {@code language} is the account's first bot's language. */
  record Pending(String userId, String email, String language, List<String> providers) {}

  /** Every owner not yet notified. */
  List<Pending> unnotified();

  /** True when this call claimed the notice; false when it was already taken. */
  boolean claim(String userId, Instant at);
}
