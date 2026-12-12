package com.expressai.web;

import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Minimal Spring Boot configuration root used only by {@code @WebMvcTest} slice tests in
 *  this module. The real application bootstrap lives in the future {@code app-bootstrap}
 *  module. */
@SpringBootApplication
public class WebTestApplication {}
