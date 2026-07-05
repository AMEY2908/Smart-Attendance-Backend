package com.smartattendance.backend.repository;

import com.smartattendance.backend.model.QrSession;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface QrSessionRepository extends JpaRepository<QrSession, Long> {
    Optional<QrSession> findByToken(String token);
    Optional<QrSession> findFirstByCourseIdAndActiveTrueOrderByCreatedAtDesc(Long courseId);
}
