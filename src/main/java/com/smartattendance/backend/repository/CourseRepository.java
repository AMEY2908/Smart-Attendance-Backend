package com.smartattendance.backend.repository;

import com.smartattendance.backend.model.Course;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CourseRepository extends JpaRepository<Course, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select c from Course c where c.id = :id")
    java.util.Optional<Course> lockById(@org.springframework.data.repository.query.Param("id") Long id);
    List<Course> findByTeacherId(Long teacherId);
}
