package com.expressai.application.service.support;

import com.expressai.application.port.out.OwnerAiGateway.ToolCall;

/** One turn may pull one conversation's raw transcript into the supervisor's context; reading
 *  more goes through {@code delegate_read}. One instance per turn. */
public final class SingleReadGuard {

  private String read;

  /** @return the refusal to hand back instead of running {@code call}, or null to run it. */
  public String refuse(ToolCall call) {
    if (!isRead(call) || read == null || read.equals(target(call))) {
      return null;
    }
    return "Error: you already read one conversation in this turn. Use delegate_read to read "
        + "several.";
  }

  /** Counts a read only once a transcript actually came back. */
  public void ran(ToolCall call, String outcome) {
    if (isRead(call) && !outcome.startsWith("Error")) {
      read = target(call);
    }
  }

  private static boolean isRead(ToolCall call) {
    return "read_conversation".equals(call.name());
  }

  private static String target(ToolCall call) {
    return String.valueOf(call.args().get("conversation_id"));
  }
}
