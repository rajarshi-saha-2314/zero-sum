package com.zerosum.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Messages travel as JSON strings; one record type per topic keeps (de)serialisation explicit. */
public class JsonMessages {

  private final ObjectMapper mapper;

  public JsonMessages(ObjectMapper mapper) {
    this.mapper = mapper;
  }

  public String write(Object message) {
    try {
      return mapper.writeValueAsString(message);
    } catch (JsonProcessingException e) {
      throw new IllegalArgumentException("Cannot serialise " + message.getClass(), e);
    }
  }

  public <T> T read(String payload, Class<T> type) {
    try {
      return mapper.readValue(payload, type);
    } catch (JsonProcessingException e) {
      throw new IllegalArgumentException("Malformed " + type.getSimpleName() + " message", e);
    }
  }
}
