package com.mkstudio.payout;

import com.mkstudio.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "instructor_payout_closings")
public class InstructorPayoutClosing {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "instructor_id", nullable = false)
    private User instructor;

    @Column(name = "instructor_name", nullable = false, length = 120)
    private String instructorName;

    @Column(name = "reference_month", nullable = false, length = 7)
    private String referenceMonth;

    @Enumerated(EnumType.STRING)
    @Column(name = "payout_model", nullable = false, length = 25)
    private PayoutModel payoutModel;

    @Column(name = "payout_fixed_cents")
    private Integer payoutFixedCents;

    @Column(name = "payout_percentage", precision = 5, scale = 2)
    private BigDecimal payoutPercentage;

    @Column(name = "completed_sessions_count", nullable = false)
    private int completedSessionsCount;

    @Column(name = "base_revenue_cents", nullable = false)
    private long baseRevenueCents;

    @Column(name = "total_payout_cents", nullable = false)
    private long totalPayoutCents;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PayoutClosingStatus status = PayoutClosingStatus.CLOSED;

    @Column(length = 500)
    private String notes;

    @Column(name = "closed_by_user_id")
    private UUID closedByUserId;

    @Column(name = "closed_by_email", length = 160)
    private String closedByEmail;

    @Column(name = "closed_by_name", length = 120)
    private String closedByName;

    @Column(name = "closed_at", nullable = false, updatable = false)
    private Instant closedAt;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "paid_by_name", length = 120)
    private String paidByName;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        if (id == null) {
            id = UUID.randomUUID();
        }
        Instant now = Instant.now();
        if (closedAt == null) {
            closedAt = now;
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

    public User getInstructor() {
        return instructor;
    }

    public void setInstructor(User instructor) {
        this.instructor = instructor;
    }

    public String getInstructorName() {
        return instructorName;
    }

    public void setInstructorName(String instructorName) {
        this.instructorName = instructorName;
    }

    public String getReferenceMonth() {
        return referenceMonth;
    }

    public void setReferenceMonth(String referenceMonth) {
        this.referenceMonth = referenceMonth;
    }

    public PayoutModel getPayoutModel() {
        return payoutModel;
    }

    public void setPayoutModel(PayoutModel payoutModel) {
        this.payoutModel = payoutModel;
    }

    public Integer getPayoutFixedCents() {
        return payoutFixedCents;
    }

    public void setPayoutFixedCents(Integer payoutFixedCents) {
        this.payoutFixedCents = payoutFixedCents;
    }

    public BigDecimal getPayoutPercentage() {
        return payoutPercentage;
    }

    public void setPayoutPercentage(BigDecimal payoutPercentage) {
        this.payoutPercentage = payoutPercentage;
    }

    public int getCompletedSessionsCount() {
        return completedSessionsCount;
    }

    public void setCompletedSessionsCount(int completedSessionsCount) {
        this.completedSessionsCount = completedSessionsCount;
    }

    public long getBaseRevenueCents() {
        return baseRevenueCents;
    }

    public void setBaseRevenueCents(long baseRevenueCents) {
        this.baseRevenueCents = baseRevenueCents;
    }

    public long getTotalPayoutCents() {
        return totalPayoutCents;
    }

    public void setTotalPayoutCents(long totalPayoutCents) {
        this.totalPayoutCents = totalPayoutCents;
    }

    public PayoutClosingStatus getStatus() {
        return status;
    }

    public void setStatus(PayoutClosingStatus status) {
        this.status = status;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public UUID getClosedByUserId() {
        return closedByUserId;
    }

    public void setClosedByUserId(UUID closedByUserId) {
        this.closedByUserId = closedByUserId;
    }

    public String getClosedByEmail() {
        return closedByEmail;
    }

    public void setClosedByEmail(String closedByEmail) {
        this.closedByEmail = closedByEmail;
    }

    public String getClosedByName() {
        return closedByName;
    }

    public void setClosedByName(String closedByName) {
        this.closedByName = closedByName;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    public void setClosedAt(Instant closedAt) {
        this.closedAt = closedAt;
    }

    public Instant getPaidAt() {
        return paidAt;
    }

    public void setPaidAt(Instant paidAt) {
        this.paidAt = paidAt;
    }

    public String getPaidByName() {
        return paidByName;
    }

    public void setPaidByName(String paidByName) {
        this.paidByName = paidByName;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
