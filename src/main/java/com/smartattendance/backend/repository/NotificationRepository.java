package com.smartattendance.backend.repository;

import com.smartattendance.backend.model.Notification;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
    boolean existsByUserIdAndTypeAndMessageStartingWithAndTimestampAfter(Long userId,
            com.smartattendance.backend.model.NotificationType type, String messagePrefix,
            java.time.LocalDateTime cutoff);
    List<Notification> findByUserIdOrderByTimestampDesc(Long userId);
}
