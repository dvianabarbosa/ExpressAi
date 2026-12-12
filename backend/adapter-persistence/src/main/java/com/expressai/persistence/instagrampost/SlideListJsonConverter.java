package com.expressai.persistence.instagrampost;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.util.List;
import java.util.Map;

/** JSON array column <-> the entity's slide rows. A dedicated wire class rather than the domain
 *  record so the stored shape is explicit and survives domain refactors. */
@Converter
public class SlideListJsonConverter
    implements AttributeConverter<List<SlideListJsonConverter.SlideJson>, String> {

  public static class SlideJson {
    public String templateKey;
    public Map<String, String> fields;
    public String imageKey;
    public boolean customImage;
    public String photoKey;
  }

  private static final ObjectMapper MAPPER = new ObjectMapper();
  private static final TypeReference<List<SlideJson>> TYPE = new TypeReference<>() {};

  @Override
  public String convertToDatabaseColumn(List<SlideJson> attribute) {
    try {
      return MAPPER.writeValueAsString(attribute == null ? List.of() : attribute);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException("could not serialize instagram post slides", e);
    }
  }

  @Override
  public List<SlideJson> convertToEntityAttribute(String dbData) {
    if (dbData == null || dbData.isBlank()) {
      return List.of();
    }
    try {
      return MAPPER.readValue(dbData, TYPE);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException("could not deserialize instagram post slides", e);
    }
  }
}
