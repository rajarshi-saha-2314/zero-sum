package com.zerosum.notification.repository;

import com.zerosum.notification.domain.Notification;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {

  List<Notification> findTop50ByRecipientIdOrderByCreatedAtDesc(UUID recipientId);

  List<Notification> findByTransferId(UUID transferId);
}
