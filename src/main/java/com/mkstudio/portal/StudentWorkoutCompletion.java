package com.mkstudio.portal;

import com.mkstudio.student.Student;
import com.mkstudio.workout.WorkoutPlan;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "student_workout_completions")
public class StudentWorkoutCompletion {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false)
    private Student student;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "workout_plan_id", nullable = false)
    private WorkoutPlan workoutPlan;

    @Column(name = "completed_date", nullable = false)
    private LocalDate completedDate;

    @Column(name = "completed_exercise_ids", nullable = false, columnDefinition = "TEXT")
    private String completedExerciseIds = "";

    @Column(name = "completed_exercises_count", nullable = false)
    private int completedExercisesCount;

    @Column(name = "total_exercises_count", nullable = false)
    private int totalExercisesCount;

    @Column(length = 500)
    private String notes;

    @Column(name = "completed_at", nullable = false, updatable = false)
    private Instant completedAt;

    @PrePersist
    void onCreate() {
        if (this.id == null) {
            this.id = UUID.randomUUID();
        }
        if (this.completedAt == null) {
            this.completedAt = Instant.now();
        }
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public Student getStudent() {
        return student;
    }

    public void setStudent(Student student) {
        this.student = student;
    }

    public WorkoutPlan getWorkoutPlan() {
        return workoutPlan;
    }

    public void setWorkoutPlan(WorkoutPlan workoutPlan) {
        this.workoutPlan = workoutPlan;
    }

    public LocalDate getCompletedDate() {
        return completedDate;
    }

    public void setCompletedDate(LocalDate completedDate) {
        this.completedDate = completedDate;
    }

    public String getCompletedExerciseIds() {
        return completedExerciseIds;
    }

    public void setCompletedExerciseIds(String completedExerciseIds) {
        this.completedExerciseIds = completedExerciseIds == null ? "" : completedExerciseIds;
    }

    public int getCompletedExercisesCount() {
        return completedExercisesCount;
    }

    public void setCompletedExercisesCount(int completedExercisesCount) {
        this.completedExercisesCount = completedExercisesCount;
    }

    public int getTotalExercisesCount() {
        return totalExercisesCount;
    }

    public void setTotalExercisesCount(int totalExercisesCount) {
        this.totalExercisesCount = totalExercisesCount;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }
}
