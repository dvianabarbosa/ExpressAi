package com.expressai.persistence.instagrampost;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.util.Map;

/** Stores a {@code Map<String, String>} (an Instagram Lab post's template field name -> value
 *  brief) as a JSON object in a single TEXT column. JSON avoids delimiter collisions with
 *  owner-entered field values, the same reasoning as {@link
 *  com.expressai.persistence.broadcast.StringListJsonConverter} for lists. */
@Converter
public class StringMapJsonConverter implements AttributeConverter<Map<String, String>, String> {

  private static final ObjectMapper MAPPER = new ObjectMapper();
  private static final TypeReference<Map<String, String>> MAP_OF_STRING = new TypeReference<>() {};

  @Override
  public String convertToDatabaseColumn(Map<String, String> attribute) {
    if (attribute == null || attribute.isEmpty()) {
      return null;
    }
    try {
      return MAPPER.writeValueAsString(attribute);
    } catch (Exception e) {
      throw new IllegalStateException("failed to serialize Instagram post fields", e);
    }
  }

  @Override
  public Map<String, String> convertToEntityAttribute(String dbData) {
    if (dbData == null || dbData.isBlank()) {
      return Map.of();
    }
    try {
      return MAPPER.readValue(dbData, MAP_OF_STRING);
    } catch (Exception e) {
      throw new IllegalStateException("failed to deserialize Instagram post fields", e);
    }
  }
}
