package com.expressai.application.config;

import com.expressai.application.policy.CreateEventGuardrail;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.RateLimitCounter;
import com.expressai.application.security.PromptInjectionDetector;
import com.expressai.application.whatsapp.CatalogOrderFlow;
import com.expressai.application.whatsapp.SurveyCommandSettings;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wires the application-layer beans whose constructors take primitive/value-type arguments
 *  (timezone, etc.) that don't autowire by default. */
@Configuration
public class CoreApplicationConfig {

  @Bean
  ZoneId businessZone(
      @Value("${expressai.business.zone:America/Sao_Paulo}") String zoneId) {
    return ZoneId.of(zoneId);
  }

  @Bean
  CreateEventGuardrail createEventGuardrail(
      RateLimitCounter counter, Clock clock, ZoneId businessZone) {
    return new CreateEventGuardrail(counter, clock, businessZone);
  }

  @Bean
  PromptInjectionDetector promptInjectionDetector() {
    return new PromptInjectionDetector();
  }

  @Bean
  CatalogOrderFlow whatsappCatalogOrderFlow() {
    return new CatalogOrderFlow();
  }

  @Bean
  SurveyCommandSettings surveyCommandSettings(
      @Value("${expressai.whatsapp.survey.command:/encuesta}") String command,
      @Value("${expressai.whatsapp.survey.flow-id:}") String flowId,
      @Value("${expressai.whatsapp.survey.phone-number-id:}") String phoneNumberId,
      @Value("${expressai.whatsapp.survey.cta:Empezar}") String ctaText,
      @Value("${expressai.whatsapp.survey.header:}") String headerText,
      @Value("${expressai.whatsapp.survey.body:¡Gracias por ayudarnos a mejorar! Pulsa para empezar la encuesta — son 5 preguntas rápidas 🙌}") String bodyText,
      @Value("${expressai.whatsapp.survey.screen:MODELO}") String screen) {
    return new SurveyCommandSettings(
        command, flowId, phoneNumberId, ctaText, headerText, bodyText, screen);
  }
}
