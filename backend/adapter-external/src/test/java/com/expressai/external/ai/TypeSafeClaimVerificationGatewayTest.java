package com.expressai.external.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expressai.application.port.out.ClaimVerificationGateway.Outcome;
import com.expressai.application.port.out.ClaimVerificationGateway.Verdict;
import com.expressai.application.port.out.OwnerAiGateway.Citation;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

class TypeSafeClaimVerificationGatewayTest {

  private static final String URL = "https://api.typesafe.test/v1/systemone";

  private MockRestServiceServer server;
  private TypeSafeClaimVerificationGateway gateway;

  @BeforeEach
  void setUp() {
    RestTemplate restTemplate = new RestTemplate();
    server = MockRestServiceServer.bindTo(restTemplate).build();
    RestClient client = RestClient.builder()
        .baseUrl("https://api.typesafe.test")
        .requestFactory(restTemplate.getRequestFactory())
        .build();
    gateway = new TypeSafeClaimVerificationGateway(client, "jev-latest");
  }

  @Test
  void verifyReturnsNoCallsWhenThereIsNothingToCheck() {
    assertThat(gateway.verify(List.of())).isEmpty();
    assertThat(gateway.verify(null)).isEmpty();
  }

  @Test
  void asksOneChoiceQuestionPerCitationAndMapsTheAnswersBack() {
    Citation open = new Citation("Abre domingos.", "Abierto todos los días.", "https://a");
    Citation closed = new Citation("Cierra los lunes.", "No cerramos nunca.", "https://b");

    server.expect(requestTo(URL))
        .andExpect(method(HttpMethod.POST))
        .andExpect(jsonPath("$.model").value("jev-latest"))
        .andExpect(jsonPath("$.state.citations[0].claim").value("Abre domingos."))
        .andExpect(jsonPath("$.state.citations[0].quote").value("Abierto todos los días."))
        .andExpect(jsonPath("$.state.citations[1].claim").value("Cierra los lunes."))
        .andExpect(jsonPath("$.questions.c0.type").value("choice"))
        .andExpect(jsonPath("$.questions.c0.criteria.supports").exists())
        .andExpect(jsonPath("$.questions.c1.type").value("choice"))
        .andRespond(withSuccess("""
            {"model":"jev-1.0.0","answers":{
              "c0":{"type":"choice","choice":"supports","confidence":0.92},
              "c1":{"type":"choice","choice":"contradicts","confidence":0.88}
            }}""", MediaType.APPLICATION_JSON));

    List<Verdict> verdicts = gateway.verify(List.of(open, closed));

    assertThat(verdicts).hasSize(2);
    assertThat(verdicts.get(0).citation()).isEqualTo(open);
    assertThat(verdicts.get(0).outcome()).isEqualTo(Outcome.SUPPORTS);
    assertThat(verdicts.get(0).confidence()).isEqualTo(0.92);
    assertThat(verdicts.get(0).flagged()).isFalse();
    assertThat(verdicts.get(1).citation()).isEqualTo(closed);
    assertThat(verdicts.get(1).outcome()).isEqualTo(Outcome.CONTRADICTS);
    assertThat(verdicts.get(1).flagged()).isTrue();
  }

  @Test
  void aLowConfidenceSupportIsStillFlagged() {
    Citation c = new Citation("claim", "quote", "https://x");
    server.expect(requestTo(URL)).andRespond(withSuccess(
        "{\"answers\":{\"c0\":{\"choice\":\"supports\",\"confidence\":0.4}}}",
        MediaType.APPLICATION_JSON));

    List<Verdict> verdicts = gateway.verify(List.of(c));

    assertThat(verdicts.get(0).outcome()).isEqualTo(Outcome.SUPPORTS);
    assertThat(verdicts.get(0).flagged())
        .as("below Verdict.CONFIDENCE_FLOOR (0.8), flagged regardless of outcome").isTrue();
  }

  @Test
  void aMissingAnswerBecomesUnsupportedAtZeroConfidenceRatherThanBeingDropped() {
    Citation c = new Citation("claim", "quote", "https://x");
    server.expect(requestTo(URL)).andRespond(withSuccess(
        "{\"answers\":{}}", MediaType.APPLICATION_JSON));

    List<Verdict> verdicts = gateway.verify(List.of(c));

    assertThat(verdicts).hasSize(1);
    assertThat(verdicts.get(0).outcome()).isEqualTo(Outcome.UNSUPPORTED);
    assertThat(verdicts.get(0).confidence()).isZero();
  }

  @Test
  void aTransportFailurePropagatesForTheCallerToTreatAsUnverified() {
    Citation c = new Citation("claim", "quote", "https://x");
    server.expect(requestTo(URL)).andRespond(withServerError());

    assertThatThrownBy(() -> gateway.verify(List.of(c))).isInstanceOf(RuntimeException.class);
  }

  @Test
  void aBatchOverTheCapOnlyAsksAboutTheFirstTwenty() {
    List<Citation> many = java.util.stream.IntStream.range(0, 25)
        .mapToObj(i -> new Citation("claim " + i, "quote " + i, "https://x/" + i))
        .toList();

    server.expect(requestTo(URL))
        .andExpect(jsonPath("$.state.citations.length()").value(20))
        .andExpect(jsonPath("$.questions.length()").value(20))
        .andRespond(withSuccess("{\"answers\":{}}", MediaType.APPLICATION_JSON));

    List<Verdict> verdicts = gateway.verify(many);

    assertThat(verdicts).hasSize(20);
  }
}
