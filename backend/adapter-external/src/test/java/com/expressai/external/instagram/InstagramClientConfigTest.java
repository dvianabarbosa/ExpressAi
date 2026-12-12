package com.expressai.external.instagram;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.net.http.HttpClient;
import org.junit.jupiter.api.Test;

class InstagramClientConfigTest {

  /** The render endpoint is cleartext http to the sibling container; the JDK client's HTTP/2
   *  default sends an h2c Upgrade there, which the Next.js server answers by dropping the
   *  socket. This pins the HTTP/1.1 choice — the wire-level failure is invisible to
   *  MockRestServiceServer, so the constructed client itself is the only thing a test can hold. */
  @Test
  void renderClientSpeaksHttp11ToTheCleartextSibling() {
    assertEquals(HttpClient.Version.HTTP_1_1,
        InstagramClientConfig.renderHttpClient(5000).version());
  }
}
