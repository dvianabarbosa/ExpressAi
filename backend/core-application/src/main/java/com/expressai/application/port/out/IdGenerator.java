package com.expressai.application.port.out;

/** Generates opaque string IDs (the MVP uses Prisma {@code cuid()}). */
public interface IdGenerator {
  String newId();
}
