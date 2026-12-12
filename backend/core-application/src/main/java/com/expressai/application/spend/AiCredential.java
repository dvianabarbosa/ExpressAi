package com.expressai.application.spend;

import com.expressai.domain.enums.PaidBy;
import java.util.Objects;

/** The key one paid call must use, and who pays for it. {@link #toString()} never prints the key,
 *  so a credential in a log line or an assertion message cannot leak it. */
public record AiCredential(String apiKey, PaidBy paidBy) {

  public AiCredential {
    Objects.requireNonNull(paidBy, "paidBy");
  }

  @Override
  public String toString() {
    return "AiCredential[paidBy=" + paidBy + "]";
  }
}
