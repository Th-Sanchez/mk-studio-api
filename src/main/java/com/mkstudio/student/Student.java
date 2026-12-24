package com.mkstudio.student;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.util.UUID;

@Entity
@Table(name = "students")
public class Student {

    @Id
    private UUID id;

    @Column(name = "full_name", nullable = false, length = 150)
    private String fullName;

    @Column(name = "birth_date", nullable = false)
    private LocalDate birthDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Gender gender;

    @Column(nullable = false, unique = true, length = 20)
    private String phone;

    @Column(length = 160)
    private String email;

    @Column(name = "address_zip_code", nullable = false, length = 10)
    private String addressZipCode;

    @Column(name = "address_street", nullable = false, length = 180)
    private String addressStreet;

    @Column(name = "address_number", nullable = false, length = 20)
    private String addressNumber;

    @Column(name = "address_complement", length = 100)
    private String addressComplement;

    @Column(name = "address_neighborhood", nullable = false, length = 120)
    private String addressNeighborhood;

    @Column(name = "address_city", nullable = false, length = 120)
    private String addressCity;

    @Column(name = "address_state", nullable = false, length = 2)
    private String addressState;

    @Column(name = "emergency_contact_name", nullable = false, length = 150)
    private String emergencyContactName;

    @Column(name = "emergency_contact_relationship", nullable = false, length = 60)
    private String emergencyContactRelationship;

    @Column(name = "emergency_contact_phone", nullable = false, length = 20)
    private String emergencyContactPhone;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StudentStatus status = StudentStatus.NEW;

    @Column(name = "inactivated_at")
    private Instant inactivatedAt;

    @Column(name = "plan_name", length = 120)
    private String planName;

    @Column(name = "monthly_fee_cents")
    private Integer monthlyFeeCents;

    @Column(name = "billing_due_day")
    private Short billingDueDay;

    @Column(name = "communications_opt_in", nullable = false)
    private boolean communicationsOptIn = true;

    @Column(name = "communications_opt_in_updated_at")
    private Instant communicationsOptInUpdatedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (this.id == null) {
            this.id = UUID.randomUUID();
        }
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public int calculateAge() {
        if (this.birthDate == null) {
            return 0;
        }
        return Math.max(0, Period.between(this.birthDate, LocalDate.now()).getYears());
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public LocalDate getBirthDate() {
        return birthDate;
    }

    public void setBirthDate(LocalDate birthDate) {
        this.birthDate = birthDate;
    }

    public Gender getGender() {
        return gender;
    }

    public void setGender(Gender gender) {
        this.gender = gender;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getAddressZipCode() {
        return addressZipCode;
    }

    public void setAddressZipCode(String addressZipCode) {
        this.addressZipCode = addressZipCode;
    }

    public String getAddressStreet() {
        return addressStreet;
    }

    public void setAddressStreet(String addressStreet) {
        this.addressStreet = addressStreet;
    }

    public String getAddressNumber() {
        return addressNumber;
    }

    public void setAddressNumber(String addressNumber) {
        this.addressNumber = addressNumber;
    }

    public String getAddressComplement() {
        return addressComplement;
    }

    public void setAddressComplement(String addressComplement) {
        this.addressComplement = addressComplement;
    }

    public String getAddressNeighborhood() {
        return addressNeighborhood;
    }

    public void setAddressNeighborhood(String addressNeighborhood) {
        this.addressNeighborhood = addressNeighborhood;
    }

    public String getAddressCity() {
        return addressCity;
    }

    public void setAddressCity(String addressCity) {
        this.addressCity = addressCity;
    }

    public String getAddressState() {
        return addressState;
    }

    public void setAddressState(String addressState) {
        this.addressState = addressState;
    }

    public String getEmergencyContactName() {
        return emergencyContactName;
    }

    public void setEmergencyContactName(String emergencyContactName) {
        this.emergencyContactName = emergencyContactName;
    }

    public String getEmergencyContactRelationship() {
        return emergencyContactRelationship;
    }

    public void setEmergencyContactRelationship(String emergencyContactRelationship) {
        this.emergencyContactRelationship = emergencyContactRelationship;
    }

    public String getEmergencyContactPhone() {
        return emergencyContactPhone;
    }

    public void setEmergencyContactPhone(String emergencyContactPhone) {
        this.emergencyContactPhone = emergencyContactPhone;
    }

    public StudentStatus getStatus() {
        return status;
    }

    public void setStatus(StudentStatus status) {
        this.status = status;
    }

    public Instant getInactivatedAt() {
        return inactivatedAt;
    }

    public void setInactivatedAt(Instant inactivatedAt) {
        this.inactivatedAt = inactivatedAt;
    }

    public String getPlanName() {
        return planName;
    }

    public void setPlanName(String planName) {
        this.planName = planName;
    }

    public Integer getMonthlyFeeCents() {
        return monthlyFeeCents;
    }

    public void setMonthlyFeeCents(Integer monthlyFeeCents) {
        this.monthlyFeeCents = monthlyFeeCents;
    }

    public Short getBillingDueDay() {
        return billingDueDay;
    }

    public void setBillingDueDay(Short billingDueDay) {
        this.billingDueDay = billingDueDay;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public boolean isCommunicationsOptIn() {
        return communicationsOptIn;
    }

    public void setCommunicationsOptIn(boolean communicationsOptIn) {
        this.communicationsOptIn = communicationsOptIn;
    }

    public Instant getCommunicationsOptInUpdatedAt() {
        return communicationsOptInUpdatedAt;
    }

    public void setCommunicationsOptInUpdatedAt(Instant communicationsOptInUpdatedAt) {
        this.communicationsOptInUpdatedAt = communicationsOptInUpdatedAt;
    }
}
