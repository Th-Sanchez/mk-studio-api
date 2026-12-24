package com.mkstudio.settings;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalTime;

@Entity
@Table(name = "studio_settings")
public class StudioSettings {

    public static final short SINGLETON_ID = 1;

    @Id
    private short id = SINGLETON_ID;

    @Column(name = "studio_name", nullable = false, length = 120)
    private String studioName = "MK Studio Personal Training";

    @Column(name = "opening_time", nullable = false)
    private LocalTime openingTime = LocalTime.of(6, 0);

    @Column(name = "closing_time", nullable = false)
    private LocalTime closingTime = LocalTime.of(21, 0);

    @Column(name = "default_session_duration_minutes", nullable = false)
    private int defaultSessionDurationMinutes = 60;

    @Column(name = "operating_days", nullable = false, length = 80)
    private String operatingDays = "MONDAY,TUESDAY,WEDNESDAY,THURSDAY,FRIDAY,SATURDAY";

    @Column(name = "cancellation_notice_hours", nullable = false)
    private int cancellationNoticeHours = 12;

    @Column(name = "reassessment_due_days", nullable = false)
    private int reassessmentDueDays = 60;

    @Column(nullable = false, length = 60)
    private String timezone = "America/Sao_Paulo";

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    @PreUpdate
    void touch() {
        this.id = SINGLETON_ID;
        this.updatedAt = Instant.now();
    }

    public short getId() {
        return id;
    }

    public void setId(short id) {
        this.id = id;
    }

    public String getStudioName() {
        return studioName;
    }

    public void setStudioName(String studioName) {
        this.studioName = studioName;
    }

    public LocalTime getOpeningTime() {
        return openingTime;
    }

    public void setOpeningTime(LocalTime openingTime) {
        this.openingTime = openingTime;
    }

    public LocalTime getClosingTime() {
        return closingTime;
    }

    public void setClosingTime(LocalTime closingTime) {
        this.closingTime = closingTime;
    }

    public int getDefaultSessionDurationMinutes() {
        return defaultSessionDurationMinutes;
    }

    public void setDefaultSessionDurationMinutes(int defaultSessionDurationMinutes) {
        this.defaultSessionDurationMinutes = defaultSessionDurationMinutes;
    }

    public String getOperatingDays() {
        return operatingDays;
    }

    public void setOperatingDays(String operatingDays) {
        this.operatingDays = operatingDays;
    }

    public int getCancellationNoticeHours() {
        return cancellationNoticeHours;
    }

    public void setCancellationNoticeHours(int cancellationNoticeHours) {
        this.cancellationNoticeHours = cancellationNoticeHours;
    }

    public int getReassessmentDueDays() {
        return reassessmentDueDays;
    }

    public void setReassessmentDueDays(int reassessmentDueDays) {
        this.reassessmentDueDays = reassessmentDueDays;
    }

    public String getTimezone() {
        return timezone;
    }

    public void setTimezone(String timezone) {
        this.timezone = timezone;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
