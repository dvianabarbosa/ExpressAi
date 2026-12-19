package com.expressai.web.error;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.spend.SpendCapReachedException;
import com.expressai.domain.enums.AiProvider;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** A refused AI call reaches the owner as a 402 that points to the billing page (specs spend-cap
 *  and ai-allowance). */
class RestExceptionHandlerSpendTest {

  private final RestExceptionHandler handler = new RestExceptionHandler();

  @Test
  void anUsedAllowanceSaysSoAndPointsToBilling() {
    var response = handler.handleSpendRefused(new SpendCapReachedException("b_1", AiProvider.GEMINI));

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.PAYMENT_REQUIRED);
    assertThat(response.getBody().error()).isEqualTo("spend_cap_reached");
    assertThat(response.getBody().message())
        .contains("monthly AI allowance").contains("Billing")
        .doesNotContain("AI keys").doesNotContain("own key");
  }
}
