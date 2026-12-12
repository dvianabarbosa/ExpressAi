package com.expressai.application.port.out;

import java.util.Map;

/** Serializes webhook payload maps to JSON, keeping the core Jackson-free. */
public interface JsonCodec {

  String toJson(Map<String, Object> value);
}
