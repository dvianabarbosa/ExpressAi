package com.expressai.web.error;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.spend.AiKeyUnavailableException;
import com.expressai.application.spend.SpendCapReachedException;
import com.expressai.domain.enums.AiProvider;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** A refused AI call reaches the owner as a 402 that names the provider and the AI keys
 *  settings (specs spend-cap and ai-provider-keys). */
class RestExceptionHandlerSpendTest {

  private final RestExceptionHandler handler = new RestExceptionHandler();

  @Test
  void anUsedAllowanceAsksForAKeyOfTheProvider() {
    var response = handler.handleSpendRefused(new SpendCapReachedException("b_1", AiProvider.GEMINI));

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.PAYMENT_REQUIRED);
    assertThat(response.getBody().error()).isEqualTo("spend_cap_reached");
    assertThat(response.getBody().message()).contains("Gemini key").contains("AI keys");
  }

  @Test
  void aFailingOwnKeyAsksToFixIt() {
    var response = handler.handleSpendRefused(new AiKeyUnavailableException(AiProvider.ANTHROPIC));

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.PAYMENT_REQUIRED);
    assertThat(response.getBody().message()).contains("Anthropic key is not working");
  }
}
