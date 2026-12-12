package com.expressai.application.port.out;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.AiGateway.AiRequest;
import com.expressai.application.port.out.AiGateway.SellableOption;
import java.util.List;
import org.junit.jupiter.api.Test;

/** {@link AiRequest#withCustomerMemoryContext} is the seam
 *  {@code IngestIncomingWhatsappMessageService}/{@code IngestIncomingInstagramMessageService} use
 *  to refresh the CUSTOMER MEMORY block for the tool follow-up turn without disturbing anything
 *  else the initial (cached) request carried. */
class AiRequestTest {

  private static AiRequest fullRequest(String customerMemoryContext) {
    return new AiRequest(
        "personality",
        List.of(),
        "user message",
        List.of("example.com"),
        List.of(),
        true,
        true,
        "owner@example.com",
        List.of(new SellableOption("id-1", "name", "desc", "EUR", 100L, 5)),
        true,
        "bot current time",
        "order cutoff",
        "batch preorder",
        "menu",
        true,
        true,
        true,
        true,
        true,
        "meal planner",
        List.of(),
        "business profile",
        customerMemoryContext);
  }

  @Test
  void withCustomerMemoryContextChangesOnlyThatComponent() {
    AiRequest original = fullRequest(null);

    AiRequest updated = original.withCustomerMemoryContext("CUSTOMER MEMORY:\n- allergies: nuts");

    assertThat(updated.customerMemoryContext()).isEqualTo("CUSTOMER MEMORY:\n- allergies: nuts");
    assertThat(updated).isEqualTo(fullRequest("CUSTOMER MEMORY:\n- allergies: nuts"));
    // Every other component is untouched: comparing against the original with just its
    // customerMemoryContext swapped in proves the wither didn't drop or reorder anything else.
    assertThat(updated.personality()).isEqualTo(original.personality());
    assertThat(updated.history()).isEqualTo(original.history());
    assertThat(updated.userMessage()).isEqualTo(original.userMessage());
    assertThat(updated.webSearchDomains()).isEqualTo(original.webSearchDomains());
    assertThat(updated.knowledgeDocuments()).isEqualTo(original.knowledgeDocuments());
    assertThat(updated.calendarEnabled()).isEqualTo(original.calendarEnabled());
    assertThat(updated.emailEnabled()).isEqualTo(original.emailEnabled());
    assertThat(updated.defaultEmailRecipient()).isEqualTo(original.defaultEmailRecipient());
    assertThat(updated.sellableOptions()).isEqualTo(original.sellableOptions());
    assertThat(updated.dailyReminderEnabled()).isEqualTo(original.dailyReminderEnabled());
    assertThat(updated.botCurrentTimeContext()).isEqualTo(original.botCurrentTimeContext());
    assertThat(updated.orderCutoffContext()).isEqualTo(original.orderCutoffContext());
    assertThat(updated.batchPreorderContext()).isEqualTo(original.batchPreorderContext());
    assertThat(updated.menuContext()).isEqualTo(original.menuContext());
    assertThat(updated.referralOrderPending()).isEqualTo(original.referralOrderPending());
    assertThat(updated.referralCampaignEnabled()).isEqualTo(original.referralCampaignEnabled());
    assertThat(updated.batchPrepayEnabled()).isEqualTo(original.batchPrepayEnabled());
    assertThat(updated.appointmentsEnabled()).isEqualTo(original.appointmentsEnabled());
    assertThat(updated.mealPlannerEnabled()).isEqualTo(original.mealPlannerEnabled());
    assertThat(updated.mealPlannerContext()).isEqualTo(original.mealPlannerContext());
    assertThat(updated.images()).isEqualTo(original.images());
    assertThat(updated.businessProfile()).isEqualTo(original.businessProfile());
  }
}
