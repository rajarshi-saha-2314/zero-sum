package com.zerosum.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.zerosum.common.events.TransferEvent;
import com.zerosum.notification.domain.Notification;
import com.zerosum.notification.repository.NotificationRepository;
import com.zerosum.notification.service.NotificationService;
import com.zerosum.notification.support.IntegrationTest;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.web.servlet.MockMvc;

@AutoConfigureMockMvc
class NotificationIT extends IntegrationTest {

  @Autowired private NotificationService service;
  @Autowired private NotificationRepository notifications;
  @Autowired private MockMvc mvc;
  @Autowired private JwtEncoder jwtEncoder;

  @Test
  void completedTransferAlertsSenderAndReceiverOnEveryChannel() {
    UUID sender = UUID.randomUUID();
    UUID receiver = UUID.randomUUID();
    TransferEvent event = event(TransferEvent.Type.TRANSFER_COMPLETED, sender, receiver, null);

    service.handle(event);

    List<Notification> sent = notifications.findByTransferId(event.transferId());
    assertThat(sent).hasSize(4);
    assertThat(sent)
        .filteredOn(n -> n.recipientId().equals(sender))
        .extracting(n -> n.channel().name())
        .containsExactlyInAnyOrder("EMAIL", "SMS");
    assertThat(sent)
        .filteredOn(n -> n.recipientId().equals(receiver))
        .allSatisfy(n -> assertThat(n.message()).contains("You received INR 1500.00"));
  }

  @Test
  void failedTransferAlertsOnlyTheSender() {
    UUID sender = UUID.randomUUID();
    TransferEvent event =
        event(TransferEvent.Type.TRANSFER_FAILED, sender, UUID.randomUUID(), "INSUFFICIENT_FUNDS");

    service.handle(event);

    assertThat(notifications.findByTransferId(event.transferId()))
        .hasSize(2)
        .allSatisfy(
            n -> {
              assertThat(n.recipientId()).isEqualTo(sender);
              assertThat(n.message()).contains("failed (INSUFFICIENT_FUNDS)");
            });
  }

  @Test
  void ownTransferToSelfIsOneAlertPerChannel() {
    UUID me = UUID.randomUUID();
    TransferEvent event = event(TransferEvent.Type.TRANSFER_COMPLETED, me, me, null);
    service.handle(event);
    assertThat(notifications.findByTransferId(event.transferId())).hasSize(2);
  }

  @Test
  void redeliveredEventIsNotSentTwice() {
    TransferEvent event =
        event(TransferEvent.Type.TRANSFER_COMPLETED, UUID.randomUUID(), UUID.randomUUID(), null);
    service.handle(event);
    service.handle(event);
    assertThat(notifications.findByTransferId(event.transferId())).hasSize(4);
  }

  @Test
  void customersSeeOnlyTheirOwnAlerts() throws Exception {
    UUID sender = UUID.randomUUID();
    service.handle(event(TransferEvent.Type.TRANSFER_COMPLETED, sender, UUID.randomUUID(), null));

    mvc.perform(get("/api/v1/notifications").header("Authorization", "Bearer " + token(sender)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(2));
    mvc.perform(
            get("/api/v1/notifications")
                .header("Authorization", "Bearer " + token(UUID.randomUUID())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(0));
    mvc.perform(get("/api/v1/notifications")).andExpect(status().isUnauthorized());
  }

  private String token(UUID subject) {
    Instant now = Instant.now();
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .issuer("zerosum")
            .subject(subject.toString())
            .issuedAt(now)
            .expiresAt(now.plusSeconds(600))
            .claim("role", "CUSTOMER")
            .build();
    return jwtEncoder
        .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
        .getTokenValue();
  }
}
