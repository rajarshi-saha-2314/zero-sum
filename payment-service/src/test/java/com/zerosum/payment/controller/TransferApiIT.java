package com.zerosum.payment.controller;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zerosum.common.events.AccountEvent;
import com.zerosum.payment.support.FakeAccountClient.FakeAccount;
import com.zerosum.payment.support.IntegrationTest;
import com.zerosum.web.security.CurrentUser;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@AutoConfigureMockMvc
class TransferApiIT extends IntegrationTest {

  @Autowired private MockMvc mvc;
  @Autowired private ObjectMapper objectMapper;

  private CurrentUser alice;
  private CurrentUser bob;
  private FakeAccount aliceAccount;
  private FakeAccount bobAccount;

  @BeforeEach
  void setUp() {
    alice = newCustomer();
    bob = newCustomer();
    aliceAccount = openAccount(alice);
    bobAccount = openAccount(bob);
  }

  /** A transfer request from Alice to Bob, sent as {@code user} (no token if null). */
  private MockHttpServletRequestBuilder transfer(CurrentUser user, String amount) {
    MockHttpServletRequestBuilder request = post("/api/v1/transfers");
    if (user != null) {
      request.header("Authorization", "Bearer " + tokenFor(user));
    }
    return request
        .header("Idempotency-Key", UUID.randomUUID().toString())
        .contentType(MediaType.APPLICATION_JSON)
        .content(
            """
            {"sourceAccountId":"%s","destinationAccountNumber":"%s","amount":%s,"type":"DOMESTIC"}
            """
                .formatted(aliceAccount.id, bobAccount.number, amount));
  }

  @Test
  void createReturns201WithLocationAndPendingState() throws Exception {
    mvc.perform(transfer(alice, "1000.00"))
        .andExpect(status().isCreated())
        .andExpect(header().string("Location", startsWith("/api/v1/transfers/")))
        .andExpect(jsonPath("$.status").value("PENDING"))
        .andExpect(jsonPath("$.fee").value(2.00))
        .andExpect(jsonPath("$.totalDebited").value(1002.00))
        .andExpect(header().exists("X-Correlation-Id"));
  }

  @Test
  void stateFollowsTheSaga() throws Exception {
    String id =
        objectMapper
            .readTree(
                mvc.perform(transfer(alice, "50000.00"))
                    .andExpect(status().isCreated())
                    .andReturn()
                    .getResponse()
                    .getContentAsString())
            .get("id")
            .asText();

    reply(UUID.fromString(id), AccountEvent.Type.DEBIT_FAILED, "INSUFFICIENT_FUNDS");

    mvc.perform(get("/api/v1/transfers/" + id).header("Authorization", "Bearer " + tokenFor(alice)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("FAILED"))
        .andExpect(jsonPath("$.failureCode").value("INSUFFICIENT_FUNDS"));
  }

  @Test
  void requestErrorsUseTheStandardErrorBody() throws Exception {
    mvc.perform(transfer(null, "1000.00"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

    mvc.perform(
            post("/api/v1/transfers")
                .header("Authorization", "Bearer " + tokenFor(alice))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

    mvc.perform(transfer(alice, "-5"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

    mvc.perform(transfer(alice, "200000.01"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("LIMIT_EXCEEDED"));
  }

  @Test
  void transferIsVisibleToBothPartiesOnly() throws Exception {
    String body =
        mvc.perform(transfer(alice, "100.00"))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    JsonNode created = objectMapper.readTree(body);
    String id = created.get("id").asText();

    mvc.perform(get("/api/v1/transfers/" + id).header("Authorization", "Bearer " + tokenFor(bob)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(id));
    mvc.perform(
            get("/api/v1/transfers/" + id)
                .header("Authorization", "Bearer " + tokenFor(newCustomer())))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRANSFER_NOT_FOUND"));
    CurrentUser admin = new CurrentUser(UUID.randomUUID(), CurrentUser.ADMIN);
    mvc.perform(get("/api/v1/transfers/" + id).header("Authorization", "Bearer " + tokenFor(admin)))
        .andExpect(status().isOk());

    mvc.perform(
            get("/api/v1/transfers")
                .param("accountId", bobAccount.id.toString())
                .header("Authorization", "Bearer " + tokenFor(bob)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)));
    // A stranger listing Bob's account sees nothing, not an error that confirms it exists.
    mvc.perform(
            get("/api/v1/transfers")
                .param("accountId", bobAccount.id.toString())
                .header("Authorization", "Bearer " + tokenFor(newCustomer())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(0)));
  }
}
