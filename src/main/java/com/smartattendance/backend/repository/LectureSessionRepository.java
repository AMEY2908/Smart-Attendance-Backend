package com.smartattendance.backend.repository;
import com.smartattendance.backend.model.LectureSession;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.*;
public interface LectureSessionRepository extends JpaRepository<LectureSession,Long> {
 @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select s from LectureSession s where s.id = :id")
 Optional<LectureSession> lockById(@Param("id") Long id);
 List<LectureSession> findByClosedAtIsNullAndClosesAtLessThanEqual(LocalDateTime now);
 List<LectureSession> findByCourseIdAndOpenedAtGreaterThanEqualAndOpenedAtLessThanOrderByOpenedAtDescIdDesc(Long courseId, LocalDateTime start, LocalDateTime end);
 Optional<LectureSession> findFirstByCourseIdAndClosedAtIsNull(Long courseId);
}
