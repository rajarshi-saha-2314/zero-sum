package com.zerosum.ledger.controller;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zerosum.common.ledger.JournalEntryRequest;
import com.zerosum.common.money.Money;
import com.zerosum.ledger.support.IntegrationTest;
import com.zerosum.web.security.CurrentUser;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@AutoConfigureMockMvc
class LedgerApiIT extends IntegrationTest {

  @Autowired private MockMvc mvc;
  @Autowired private ObjectMapper json;

  private String bearer(UUID subject, String role) {
    return "Bearer " + tokenFor(subject, role);
  }

  private String serviceToken() {
    // Service tokens carry the service name as subject; CurrentUser needs a UUID only for users.
    return bearer(UUID.randomUUID(), CurrentUser.SERVICE);
  }

  @Test
  void servicesRecordEntriesIdempotently() throws Exception {
    String body =
        json.writeValueAsString(
            JournalEntryRequest.deposit(UUID.randomUUID(), UUID.randomUUID(), Money.inr("10.00")));

    mvc.perform(
            post("/internal/v1/journal-entries")
                .header("Authorization", serviceToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.replayed").value(false));
    mvc.perform(
            post("/internal/v1/journal-entries")
                .header("Authorization", serviceToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.replayed").value(true));
  }

  @Test
  void customersCannotWriteToTheLedger() throws Exception {
    mvc.perform(
            post("/internal/v1/journal-entries")
                .header("Authorization", bearer(UUID.randomUUID(), CurrentUser.CUSTOMER))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
  }

  @Test
  void unbalancedEntryGets422() throws Exception {
    mvc.perform(
            post("/internal/v1/journal-entries")
                .header("Authorization", serviceToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"reference":"X:%s","type":"TRANSFER","currency":"INR","lines":[
                      {"accountId":"%s","direction":"DEBIT","amount":10.00},
                      {"accountId":"%s","direction":"CREDIT","amount":9.00}]}
                    """
                        .formatted(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID())))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("UNBALANCED_ENTRY"));
  }

  @Test
  void historyIsVisibleToTheOwnerAndAdminsOnly() throws Exception {
    UUID owner = UUID.randomUUID();
    UUID account = UUID.randomUUID();
    accounts.setOwner(account, owner);
    deposit(account, "40.00");

    mvc.perform(
            get("/api/v1/ledger/accounts/{id}/entries", account)
                .header("Authorization", bearer(owner, CurrentUser.CUSTOMER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)))
        .andExpect(jsonPath("$[0].direction").value("CREDIT"))
        .andExpect(jsonPath("$[0].amount").value(40.00));
    mvc.perform(
            get("/api/v1/ledger/accounts/{id}/entries", account)
                .header("Authorization", bearer(UUID.randomUUID(), CurrentUser.CUSTOMER)))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));
    mvc.perform(
            get("/api/v1/ledger/accounts/{id}/entries", account)
                .header("Authorization", bearer(UUID.randomUUID(), CurrentUser.ADMIN)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)));
  }

  @Test
  void reconciliationIsAdminOnly() throws Exception {
    mvc.perform(
            post("/api/v1/admin/reconciliation/run")
                .header("Authorization", bearer(UUID.randomUUID(), CurrentUser.CUSTOMER)))
        .andExpect(status().isForbidden());

    String admin = bearer(UUID.randomUUID(), CurrentUser.ADMIN);
    mvc.perform(post("/api/v1/admin/reconciliation/run").header("Authorization", admin))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("COMPLETED"))
        .andExpect(jsonPath("$.mismatchCount").value(0));
    mvc.perform(get("/api/v1/admin/reconciliation/reports").header("Authorization", admin))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].status").value("COMPLETED"));
  }
}
