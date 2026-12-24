package com.mkstudio.settings;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "studio_plan_templates")
public class StudioPlanTemplate {

    @Id
    private UUID id;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(name = "monthly_fee_cents", nullable = false)
    private int monthlyFeeCents;

    @Column(name = "default_due_day", nullable = false)
    private short defaultDueDay = 10;

    @Column(name = "weekly_frequency")
    private Short weeklyFrequency;

    @Column(length = 300)
    private String description;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "display_order", nullable = false)
    private int displayOrder = 0;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        if (id == null) {
            id = UUID.randomUUID();
        }
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public int getMonthlyFeeCents() {
        return monthlyFeeCents;
    }

    public void setMonthlyFeeCents(int monthlyFeeCents) {
        this.monthlyFeeCents = monthlyFeeCents;
    }

    public short getDefaultDueDay() {
        return defaultDueDay;
    }

    public void setDefaultDueDay(short defaultDueDay) {
        this.defaultDueDay = defaultDueDay;
    }

    public Short getWeeklyFrequency() {
        return weeklyFrequency;
    }

    public void setWeeklyFrequency(Short weeklyFrequency) {
        this.weeklyFrequency = weeklyFrequency;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public int getDisplayOrder() {
        return displayOrder;
    }

    public void setDisplayOrder(int displayOrder) {
        this.displayOrder = displayOrder;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
