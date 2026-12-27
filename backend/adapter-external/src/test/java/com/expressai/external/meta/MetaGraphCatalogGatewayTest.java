package com.expressai.external.meta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expressai.application.port.out.MetaCatalogGateway;
import com.expressai.application.port.out.MetaCatalogGateway.CatalogInfo;
import com.expressai.application.port.out.MetaCatalogGateway.CatalogProduct;
import com.expressai.application.port.out.MetaCatalogGateway.ProductSpec;
import com.expressai.domain.exception.MetaCatalogException;
import com.expressai.domain.id.MetaCatalogId;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

class MetaGraphCatalogGatewayTest {

  private static final String API_VERSION = "v21.0";

  private RestTemplate template;
  private MockRestServiceServer server;
  private MetaCatalogGateway gateway;

  @BeforeEach
  void setUp() {
    template = new RestTemplate();
    server = MockRestServiceServer.bindTo(template).build();

    // Mirror MetaCatalogClientConfig: widen the JSON converter to also accept text/javascript,
    // because Meta's Commerce endpoints return that content-type instead of application/json.
    MappingJackson2HttpMessageConverter jsonConverter = new MappingJackson2HttpMessageConverter();
    List<MediaType> supported = new ArrayList<>(jsonConverter.getSupportedMediaTypes());
    supported.add(MediaType.parseMediaType("text/javascript"));
    jsonConverter.setSupportedMediaTypes(supported);

    RestClient client =
        RestClient.builder()
            .baseUrl("https://graph.facebook.test")
            .defaultHeader("Authorization", "Bearer cat-token")
            .requestFactory(template.getRequestFactory())
            .messageConverters(c -> {
              c.removeIf(mc -> mc instanceof MappingJackson2HttpMessageConverter);
              c.add(jsonConverter);
            })
            .build();

    gateway = new MetaGraphCatalogGateway(client, API_VERSION);
  }

  @Test
  void createCatalogPostsToBusinessAndReturnsId() {
    server
        .expect(requestTo("https://graph.facebook.test/v21.0/biz-42/owned_product_catalogs"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("Authorization", "Bearer cat-token"))
        .andExpect(content().contentType(MediaType.APPLICATION_JSON))
        .andExpect(content().json("{\"name\":\"Mi'u Marmitas\"}"))
        .andRespond(withSuccess("{\"id\":\"9876543210\"}", MediaType.APPLICATION_JSON));

    MetaCatalogId id = gateway.createCatalog("biz-42", "Mi'u Marmitas");

    assertThat(id.value()).isEqualTo("9876543210");
    server.verify();
  }

  @Test
  void createCatalogAcceptsTextJavascriptResponseFromMeta() {
    // Meta's Commerce endpoints return text/javascript;charset=UTF-8 instead of application/json.
    // The gateway's RestClient widens the JSON converter to accept that media type.
    server
        .expect(requestTo("https://graph.facebook.test/v21.0/biz-42/owned_product_catalogs"))
        .andRespond(
            withSuccess("{\"id\":\"9876543210\"}", MediaType.parseMediaType("text/javascript;charset=UTF-8")));

    MetaCatalogId id = gateway.createCatalog("biz-42", "Mi'u Marmitas");

    assertThat(id.value()).isEqualTo("9876543210");
  }

  @Test
  void getCatalogReadsNameAndBusiness() {
    server.expect(requestTo("https://graph.facebook.test/v21.0/cat-1?fields=id,name,business"))
        .andExpect(method(HttpMethod.GET))
        .andRespond(withSuccess("{\"id\":\"cat-1\",\"name\":\"Menu\",\"business\":{\"id\":\"biz-9\"}}",
            MediaType.APPLICATION_JSON));

    CatalogInfo info = gateway.getCatalog("cat-1");

    assertThat(info).isEqualTo(new CatalogInfo("cat-1", "Menu", "biz-9"));
  }

  @Test
  void listProductsFollowsPagingAndMapsEveryField() {
    server.expect(requestTo("https://graph.facebook.test/v21.0/cat-1/products?fields=id%2Cretailer_id%2Cname%2Cdescription%2Cprice%2Ccurrency%2Cavailability%2Cinventory%2Cimage_url%2Cproduct_type&limit=100"))
        .andRespond(withSuccess("{\"data\":[{\"id\":\"p1\",\"retailer_id\":\"lentejas-7f3a\",\"name\":\"Lentejas\","
            + "\"description\":\"Con arroz\",\"price\":\"9,00 €\",\"currency\":\"EUR\",\"availability\":\"in stock\","
            + "\"inventory\":12,\"image_url\":\"https://img/1.jpg\",\"product_type\":\"Lunes\"}],"
            + "\"paging\":{\"next\":\"https://graph.facebook.com/v21.0/cat-1/products?after=abc\"}}",
            MediaType.APPLICATION_JSON));
    server.expect(requestTo("https://graph.facebook.test/v21.0/cat-1/products?after=abc"))
        .andRespond(withSuccess("{\"data\":[{\"id\":\"p2\",\"retailer_id\":\"feijoada-1a2b\",\"name\":\"Feijoada\","
            + "\"price\":\"10.00 EUR\",\"availability\":\"out of stock\"}]}", MediaType.APPLICATION_JSON));

    List<CatalogProduct> products = gateway.listProducts("cat-1");

    assertThat(products).containsExactly(
        new CatalogProduct("p1", "lentejas-7f3a", "Lentejas", "Con arroz", "EUR", 900L,
            "https://img/1.jpg", true, 12, "Lunes"),
        new CatalogProduct("p2", "feijoada-1a2b", "Feijoada", null, "EUR", 1000L, null, false, null, null));
  }

  @Test
  void createProductPostsMinorUnitsAndReturnsMetaId() {
    server.expect(requestTo("https://graph.facebook.test/v21.0/cat-1/products"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().json("{\"retailer_id\":\"lentejas-7f3a\",\"name\":\"Lentejas\",\"description\":\"Con arroz\","
            + "\"price\":900,\"currency\":\"EUR\",\"availability\":\"in stock\",\"inventory\":12,"
            + "\"image_url\":\"https://img/1.jpg\",\"url\":\"https://ana.example\",\"product_type\":\"Lunes\"}"))
        .andRespond(withSuccess("{\"id\":\"p1\"}", MediaType.APPLICATION_JSON));

    String id = gateway.createProduct("cat-1", new ProductSpec("lentejas-7f3a", "Lentejas", "Con arroz",
        900L, "EUR", true, 12, "https://img/1.jpg", "https://ana.example", "Lunes"));

    assertThat(id).isEqualTo("p1");
  }

  @Test
  void updateProductSendsOnlyNonNullFields() {
    server.expect(requestTo("https://graph.facebook.test/v21.0/p1"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().json("{\"price\":950,\"availability\":\"out of stock\"}", true))
        .andRespond(withSuccess("{\"success\":true}", MediaType.APPLICATION_JSON));

    gateway.updateProduct("p1", new ProductSpec(null, null, null, 950L, null, false, null, null, null, null));

    server.verify();
  }

  @Test
  void deleteProductIssuesDelete() {
    server.expect(requestTo("https://graph.facebook.test/v21.0/p1")).andExpect(method(HttpMethod.DELETE))
        .andRespond(withSuccess("{\"success\":true}", MediaType.APPLICATION_JSON));
    gateway.deleteProduct("p1");
    server.verify();
  }

  @Test
  void setInventoryWritesInventoryAndAvailability() {
    server.expect(requestTo("https://graph.facebook.test/v21.0/p1")).andExpect(method(HttpMethod.POST))
        .andExpect(content().json("{\"inventory\":0,\"availability\":\"out of stock\"}", true))
        .andRespond(withSuccess("{\"success\":true}", MediaType.APPLICATION_JSON));
    gateway.setInventory("p1", 0, false);
    server.verify();
  }

  @Test
  void wabaDisconnectAndList() {
    server.expect(requestTo("https://graph.facebook.test/v21.0/waba-1/product_catalogs?catalog_id=cat-1"))
        .andExpect(method(HttpMethod.DELETE))
        .andRespond(withSuccess("{\"success\":true}", MediaType.APPLICATION_JSON));
    server.expect(requestTo("https://graph.facebook.test/v21.0/waba-1/product_catalogs?fields=id&limit=100"))
        .andRespond(withSuccess("{\"data\":[{\"id\":\"cat-1\"},{\"id\":\"cat-2\"}]}", MediaType.APPLICATION_JSON));

    gateway.disconnectFromWaba("waba-1", "cat-1");
    assertThat(gateway.listWabaCatalogIds("waba-1")).containsExactly("cat-1", "cat-2");
    server.verify();
  }

  @Test
  void graphErrorsBecomeMetaCatalogExceptionWithMetaMessage() {
    server.expect(requestTo("https://graph.facebook.test/v21.0/cat-1/products"))
        .andRespond(withBadRequest().contentType(MediaType.APPLICATION_JSON)
            .body("{\"error\":{\"message\":\"(#100) Invalid parameter\",\"code\":100}}"));

    assertThatThrownBy(() -> gateway.createProduct("cat-1",
        new ProductSpec("x", "X", null, 100L, "EUR", true, null, "https://i", "https://u", null)))
        .isInstanceOf(MetaCatalogException.class)
        .hasMessageContaining("(#100) Invalid parameter")
        .extracting("metaCode").isEqualTo("100");
  }
}
