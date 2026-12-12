package com.expressai.domain.enums;

/** The AI providers an owner may bring their own key for (spec ai-provider-keys, V132). Stored in
 *  {@code account_ai_keys.provider} by name; {@code AiProviderTest} pins the list. */
public enum AiProvider {
  ANTHROPIC,
  OPENAI,
  GEMINI
}
