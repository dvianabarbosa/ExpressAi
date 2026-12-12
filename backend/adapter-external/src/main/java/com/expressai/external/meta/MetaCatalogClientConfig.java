package com.expressai.external.meta;

import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.web.client.RestClient;

/**
 * Wires the RestClient used by {@link MetaGraphCatalogGateway} against Meta's Graph API. Catalog
 * management requires the {@code catalog_management} permission, which is normally a separate
 * system-user token from the WABA messaging token — that's why we don't reuse {@code
 * wabaGraphRestClient}. The base URL defaults to the same Graph API host.
 *
 * <p>Meta's Commerce/Catalog endpoints return responses with {@code Content-Type:
 * text/javascript;charset=UTF-8} — a JSONP-era quirk Facebook never cleaned up. The default
 * Jackson converter only accepts {@code application/json}, so we widen its supported media types
 * to also include {@code text/javascript}; otherwise every catalog response trips
 * {@code UnknownContentTypeException}.
 */
@Configuration
class MetaCatalogClientConfig {

  @Bean
  RestClient metaCatalogRestClient(
      @Value("${expressai.meta.catalog.graph-base-url:https://graph.facebook.com}") String baseUrl,
      @Value("${expressai.meta.catalog.access-token}") String accessToken,
      RestClient.Builder builder) {
    MappingJackson2HttpMessageConverter jsonConverter = new MappingJackson2HttpMessageConverter();
    List<MediaType> supported = new ArrayList<>(jsonConverter.getSupportedMediaTypes());
    supported.add(MediaType.parseMediaType("text/javascript"));
    jsonConverter.setSupportedMediaTypes(supported);

    return builder
        .baseUrl(baseUrl)
        .defaultHeader("Authorization", "Bearer " + accessToken)
        .messageConverters(converters -> {
          converters.removeIf(c -> c instanceof MappingJackson2HttpMessageConverter);
          converters.add(jsonConverter);
        })
        .build();
  }
}
