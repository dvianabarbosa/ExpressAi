package com.expressai;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Single deployable for the ExpressAi backend. Component-scans every adapter module so that
 *  Spring Boot picks up controllers, repositories, gateways, and configurations. */
@SpringBootApplication
@EnableScheduling
@ComponentScan(basePackages = {
    "com.expressai.application",
    "com.expressai.persistence",
    "com.expressai.external",
    "com.expressai.web",
    "com.expressai.scheduling",
    "com.expressai.spend"})
@org.springframework.boot.autoconfigure.domain.EntityScan(basePackages = "com.expressai.persistence")
@org.springframework.data.jpa.repository.config.EnableJpaRepositories(basePackages = "com.expressai.persistence")
public class ExpressAiApplication {

  public static void main(String[] args) {
    SpringApplication.run(ExpressAiApplication.class, args);
  }
}
