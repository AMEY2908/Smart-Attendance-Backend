package com.smartattendance.backend.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "courses")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Course {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String code;

    @Column(nullable = false)
    private String name;

    private String department;

    private Integer credits;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "teacher_id")
    private User teacher;

    // ---- Schedule fields (embedded for simplicity) ----
    private String dayOfWeek;
    private String startTime;   // "09:00"
    private String endTime;     // "10:30"
    private String roomNumber;
    private String building;
    private boolean archived;

    private Double roomLatitude;
    private Double roomLongitude;
    private Integer geofenceRadiusMeters;
}
