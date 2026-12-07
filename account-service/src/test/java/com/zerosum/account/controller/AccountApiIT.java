package com.zerosum.account.controller;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zerosum.account.support.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** End-to-end through HTTP, security and JSON (no mocks). */
@AutoConfigureMockMvc
class AccountApiIT extends IntegrationTest {

  @Autowired private MockMvc mvc;
  @Autowired private ObjectMapper json;

  @Test
  void registerLoginOpenDepositWithdrawFlow() throws Exception {
    String token = registerAndLogin(randomEmail());

    String accountId =
        field(
            perform(post("/api/v1/accounts"), token, "{\"type\":\"SAVINGS\"}")
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, notNullValue()))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.balance").value(0)),
            "id");

    deposit(token, accountId, UUID.randomUUID(), "1000.00")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.operation").value("DEPOSIT"))
        .andExpect(jsonPath("$.balanceAfter").value(1000.00));

    perform(post("/api/v1/accounts/{id}/withdraw", accountId), token, amount("250.50"))
        .andExpect(status().isBadRequest()) // no Idempotency-Key
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

    perform(
            post("/api/v1/accounts/{id}/withdraw", accountId)
                .header("Idempotency-Key", UUID.randomUUID().toString()),
            token,
            amount("250.50"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.balanceAfter").value(749.50));

    perform(get("/api/v1/accounts/{id}", accountId), token, null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.balance").value(749.50));
    perform(get("/api/v1/accounts"), token, null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)));
  }

  @Test
  void businessRuleViolationsReturnStableErrorCodes() throws Exception {
    String token = registerAndLogin(randomEmail());
    String accountId = openSavings(token);

    perform(
            post("/api/v1/accounts/{id}/withdraw", accountId)
                .header("Idempotency-Key", UUID.randomUUID().toString()),
            token,
            amount("1.00"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("INSUFFICIENT_FUNDS"))
        .andExpect(jsonPath("$.traceId").value(notNullValue()));

    deposit(token, accountId, UUID.randomUUID(), "100000.01")
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("LIMIT_EXCEEDED"));

    deposit(token, accountId, UUID.randomUUID(), "10.005")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

    deposit(token, accountId, UUID.randomUUID(), "-5.00")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

    UUID key = UUID.randomUUID();
    deposit(token, accountId, key, "10.00").andExpect(status().isOk());
    deposit(token, accountId, key, "20.00")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("IDEMPOTENCY_CONFLICT"));
  }

  @Test
  void customersCannotSeeEachOthersAccounts() throws Exception {
    String alice = registerAndLogin(randomEmail());
    String bob = registerAndLogin(randomEmail());
    String aliceAccount = openSavings(alice);

    perform(get("/api/v1/accounts/{id}", aliceAccount), bob, null)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));
    deposit(bob, aliceAccount, UUID.randomUUID(), "1.00").andExpect(status().isNotFound());
  }

  @Test
  void requestsWithoutAValidTokenAreRejected() throws Exception {
    mvc.perform(get("/api/v1/accounts"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
        .andExpect(jsonPath("$.traceId").value(notNullValue()))
        .andExpect(header().exists("X-Correlation-Id"));

    String token = registerAndLogin(randomEmail());
    String tampered = token.substring(0, token.length() - 4) + "AAAA";
    perform(get("/api/v1/accounts"), tampered, null).andExpect(status().isUnauthorized());
  }

  @Test
  void registrationAndLoginErrors() throws Exception {
    String email = randomEmail();
    registerAndLogin(email);

    mvc.perform(
            post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(registerBody(email.toUpperCase())))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_REGISTERED"));

    mvc.perform(
            post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"wrong-password\"}"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

    mvc.perform(
            post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"not-an-email\",\"password\":\"short\",\"fullName\":\"\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
  }

  // --- helpers ---

  private String registerAndLogin(String email) throws Exception {
    mvc.perform(
            post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(registerBody(email)))
        .andExpect(status().isCreated());
    return field(
        mvc.perform(
                post("/api/v1/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.tokenType").value("Bearer")),
        "accessToken");
  }

  private String openSavings(String token) throws Exception {
    return field(
        perform(post("/api/v1/accounts"), token, "{\"type\":\"SAVINGS\"}")
            .andExpect(status().isCreated()),
        "id");
  }

  private ResultActions deposit(String token, String accountId, UUID key, String value)
      throws Exception {
    return perform(
        post("/api/v1/accounts/{id}/deposit", accountId).header("Idempotency-Key", key.toString()),
        token,
        amount(value));
  }

  private ResultActions perform(
      org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
      String token,
      String body)
      throws Exception {
    request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    if (body != null) {
      request.contentType(MediaType.APPLICATION_JSON).content(body);
    }
    return mvc.perform(request);
  }

  private String field(ResultActions result, String name) throws Exception {
    JsonNode node = json.readTree(result.andReturn().getResponse().getContentAsString());
    return node.get(name).asText();
  }

  private static String amount(String value) {
    return "{\"amount\":" + value + "}";
  }

  private static String registerBody(String email) {
    return "{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\",\"fullName\":\"Test\"}";
  }
}
