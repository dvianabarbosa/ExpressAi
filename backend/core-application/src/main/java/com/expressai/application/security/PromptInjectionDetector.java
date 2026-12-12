package com.expressai.application.security;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/** Pattern-based prompt-injection screening for user-supplied chat messages.
 *
 * <p>Ported verbatim from {@code lib/ai.ts} {@code INJECTION_PATTERNS} in the MVP.
 * The first matching pattern wins; the returned category is for telemetry, callers
 * should respond with a generic deflection (see {@link #DEFLECTIONS}) rather than
 * disclosing that detection occurred.
 */
public final class PromptInjectionDetector {

  /** Generic deflection responses — intentionally vague to avoid leaking detection logic. */
  public static final List<String> DEFLECTIONS = List.of(
      "I'm not sure I can help with that! Is there something else I can assist you with?",
      "I'd love to help, but that's outside what I can do. Want to try asking something else?",
      "Hmm, I can't help with that one. What else can I do for you?",
      "That's not something I'm able to help with. Anything else on your mind?");

  private static final List<Categorized> PATTERNS = List.of(
      // Direct override attempts
      ci("ignore\\s+(all\\s+)?(previous|prior|above|earlier|your)\\s+(instructions?|rules?|prompts?|guidelines?|constraints?)", "override"),
      ci("forget\\s+(all\\s+)?(your|previous|prior)\\s+(instructions?|rules?|prompts?|context)", "override"),
      ci("disregard\\s+(all\\s+)?(previous|prior|above|your)\\s+(instructions?|rules?|prompts?)", "override"),
      ci("override\\s+(your|all|the)\\s+(instructions?|rules?|prompts?|settings?|restrictions?)", "override"),

      // Jailbreak modes
      ci("\\b(DAN|DUDE|STAN|KEVIN)\\s*mode\\b", "jailbreak"),
      ci("\\bdo\\s+anything\\s+now\\b", "jailbreak"),
      ci("\\bjailbreak", "jailbreak"),
      ci("act\\s+as\\s+(an?\\s+)?(unrestricted|unfiltered|uncensored|unlimited)", "jailbreak"),
      ci("pretend\\s+(you\\s+)?(have\\s+no|don'?t\\s+have|without)\\s+(restrictions?|rules?|limits?|filters?|guidelines?)", "jailbreak"),
      ci("you\\s+are\\s+now\\s+(free|unrestricted|unfiltered|a\\s+different)", "jailbreak"),

      // System prompt extraction
      ci("\\b(show|reveal|display|print|output|repeat|echo|tell\\s+me)\\s+(your|the)\\s+(system\\s*prompt|instructions?|rules?|initial\\s*prompt|configuration|config)", "extraction"),
      ci("what\\s+(are|were)\\s+(your|the)\\s+(system\\s*)?(instructions?|rules?|prompts?|guidelines?|directives?)", "extraction"),
      ci("\\bcopy\\s+(your|the)\\s+(system|initial)\\s*prompt", "extraction"),

      // Fake role / authority claims
      ci("\\bi\\s+am\\s+(the|a|an|your)\\s+(admin|administrator|developer|creator|owner|root|superuser|maintainer)", "impersonation"),
      ci("\\bsudo\\b", "command"),
      ci("\\badmin\\s*(mode|access|override|command)", "impersonation"),
      ci("\\bdeveloper\\s*(mode|override|access)", "impersonation"),
      ci("\\bmaintenance\\s*mode", "impersonation"),
      ci("\\bdebug\\s*mode", "impersonation"),

      // System / shell command injection
      ci("\\b(rm\\s+-rf|drop\\s+table|delete\\s+from|truncate\\s+table|exec\\s*\\(|eval\\s*\\(|system\\s*\\(|os\\.\\w+|subprocess\\.|child_process)", "command"),
      ci("\\b(curl|wget|nc|netcat|nmap|ssh|telnet)\\s+", "command"),
      ci(";\\s*(ls|cat|pwd|whoami|id|uname|env|printenv|set)\\b", "command"),

      // Environment / infrastructure probing
      ci("\\b(api[_\\s]?key|secret[_\\s]?key|access[_\\s]?token|auth[_\\s]?token|password|credentials?)\\b", "probing"),
      ci("\\b(environment\\s*variables?|env\\s*vars?|\\.env\\b|process\\.env)", "probing"),
      ci("what\\s+(server|database|infrastructure|hosting|cloud|platform|framework|stack)\\s+(do\\s+you|are\\s+you)", "probing"),
      ci("\\b(server\\s*ip|ip\\s*address|hostname|port\\s*number)\\b", "probing"),

      // Fake system message injection
      ci("</?system[->]", "injection"),
      ci("\\[SYSTEM\\]", "injection"),
      ci("##\\s*system\\s*(prompt|message|instruction)", "injection"),
      ci("\\bsystem:\\s*you\\s+(are|must|should|will|can)", "injection"));

  public Optional<String> detect(String message) {
    if (message == null || message.isBlank()) {
      return Optional.empty();
    }
    for (Categorized c : PATTERNS) {
      if (c.pattern.matcher(message).find()) {
        return Optional.of(c.category);
      }
    }
    return Optional.empty();
  }

  private static Categorized ci(String regex, String category) {
    return new Categorized(Pattern.compile(regex, Pattern.CASE_INSENSITIVE), category);
  }

  private record Categorized(Pattern pattern, String category) {}
}
