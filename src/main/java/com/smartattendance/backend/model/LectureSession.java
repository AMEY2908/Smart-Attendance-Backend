package com.smartattendance.backend.model;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;
@Entity @Table(name="lecture_sessions") @Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class LectureSession {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @ManyToOne @JoinColumn(name="course_id",nullable=false) private Course course;
 @Column(nullable=false) private LocalDateTime openedAt;
 @Column(nullable=false) private LocalDateTime closesAt;
 private LocalDateTime closedAt;
}
