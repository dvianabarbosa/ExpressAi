package com.expressai.application.port.out;

/** One-way hashing of public-API keys for storage and lookup (SHA-256, hex). */
public interface KeyHasher {

  String sha256Hex(String raw);
}
