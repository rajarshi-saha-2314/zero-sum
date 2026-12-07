package com.zerosum.notification.controller;

import com.zerosum.notification.repository.NotificationRepository;
import com.zerosum.web.security.CurrentUser;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

  public record NotificationResponse(
      UUID id,
      UUID transferId,
      String channel,
      String eventType,
      String message,
      Instant createdAt) {}

  private final NotificationRepository notifications;

  public NotificationController(NotificationRepository notifications) {
    this.notifications = notifications;
  }

  /** The caller's latest 50 alerts. */
  @GetMapping
  public List<NotificationResponse> mine(@AuthenticationPrincipal Jwt jwt) {
    return notifications
        .findTop50ByRecipientIdOrderByCreatedAtDesc(CurrentUser.from(jwt).id())
        .stream()
        .map(
            n ->
                new NotificationResponse(
                    n.id(),
                    n.transferId(),
                    n.channel().name(),
                    n.eventType(),
                    n.message(),
                    n.createdAt()))
        .toList();
  }
}
