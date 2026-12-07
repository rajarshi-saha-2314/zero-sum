package com.zerosum.web.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zerosum.common.exception.ErrorCode;
import java.io.IOException;
import java.util.function.Supplier;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/** Turns RestClient failures into {@link RemoteCallException}s with the remote error code. */
public final class RemoteCalls {

  private RemoteCalls() {}

  /** Status handler for {@code RestClient.Builder#defaultStatusHandler}. */
  public static RestClient.ResponseSpec.ErrorHandler apiErrorHandler(ObjectMapper objectMapper) {
    return (request, response) -> {
      HttpStatusCode status = response.getStatusCode();
      if (status.is4xxClientError()) {
        JsonNode error = readTree(objectMapper, response.getBody().readAllBytes());
        String message = text(error, "message");
        throw RemoteCallException.rejected(
            parseCode(text(error, "code")), message != null ? message : "Rejected with " + status);
      }
      throw RemoteCallException.unavailable(
          request.getMethod() + " " + request.getURI().getPath() + " failed with " + status, null);
    };
  }

  /** Runs a call; network-level failures (timeout, refused) become "outcome unknown". */
  public static <T> T call(Supplier<T> call) {
    try {
      return call.get();
    } catch (ResourceAccessException e) {
      throw RemoteCallException.unavailable("Service unreachable: " + e.getMessage(), e);
    }
  }

  // Reads only code/message from the ApiError body: the error code must survive even if another
  // field (e.g. the timestamp) can't be mapped.
  private static JsonNode readTree(ObjectMapper objectMapper, byte[] body) {
    try {
      return body.length == 0 ? null : objectMapper.readTree(body);
    } catch (IOException e) {
      return null;
    }
  }

  private static String text(JsonNode node, String field) {
    JsonNode value = node == null ? null : node.get(field);
    return value != null && value.isTextual() ? value.asText() : null;
  }

  private static ErrorCode parseCode(String code) {
    if (code == null) {
      return ErrorCode.VALIDATION_FAILED;
    }
    try {
      return ErrorCode.valueOf(code);
    } catch (IllegalArgumentException unknown) {
      return ErrorCode.VALIDATION_FAILED;
    }
  }
}
