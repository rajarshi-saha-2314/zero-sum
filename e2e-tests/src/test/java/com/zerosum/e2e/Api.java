package com.zerosum.e2e;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;

/** Direct API calls for test setup (e.g. a second customer to pay), through the same /api path. */
final class Api {

  private static final HttpClient HTTP = HttpClient.newHttpClient();
  private static final ObjectMapper JSON = new ObjectMapper();

  private Api() {}

  static JsonNode call(String method, String path, String token, String body) throws Exception {
    HttpRequest.Builder request =
        HttpRequest.newBuilder(URI.create(E2EConfig.baseUrl() + "/api" + path))
            .header("Content-Type", "application/json")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .method(
                method,
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body));
    if (token != null) {
      request.header("Authorization", "Bearer " + token);
    }
    HttpResponse<String> response = HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
    if (response.statusCode() >= 300) {
      throw new IllegalStateException(method + " " + path + " -> " + response.statusCode() + " " + response.body());
    }
    return response.body().isEmpty() ? null : JSON.readTree(response.body());
  }

  /** Registers a customer with one funded account; returns its account number. */
  static String customerWithAccount(String email, String deposit) throws Exception {
    call("POST", "/v1/auth/register", null,
        "{\"email\":\"" + email + "\",\"password\":\"" + E2EConfig.PASSWORD + "\",\"fullName\":\"Payee\"}");
    String token = call("POST", "/v1/auth/login", null,
        "{\"email\":\"" + email + "\",\"password\":\"" + E2EConfig.PASSWORD + "\"}").get("accessToken").asText();
    JsonNode account = call("POST", "/v1/accounts", token, "{\"type\":\"SAVINGS\"}");
    if (deposit != null) {
      call("POST", "/v1/accounts/" + account.get("id").asText() + "/deposit", token, "{\"amount\":" + deposit + "}");
    }
    return account.get("accountNumber").asText();
  }
}
