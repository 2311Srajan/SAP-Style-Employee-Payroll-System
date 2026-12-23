package com.srajan.hr.data;

import com.srajan.hr.core.LeaveType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "leave_requests")
public class LeaveRequest {
    public enum Status { PENDING, APPROVED, REJECTED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String employeeId;
    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private LeaveType type;
    private int days;
    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private Status status = Status.PENDING;
    private String decidedBy;

    protected LeaveRequest() {
    }

    public LeaveRequest(String employeeId, LeaveType type, int days) {
        this.employeeId = employeeId;
        this.type = type;
        this.days = days;
    }

    public void decide(Status decision, String by) {
        status = decision;
        decidedBy = by;
    }

    public Long getId() {
        return id;
    }

    public String getEmployeeId() {
        return employeeId;
    }

    public LeaveType getType() {
        return type;
    }

    public int getDays() {
        return days;
    }

    public Status getStatus() {
        return status;
    }

    public String getDecidedBy() {
        return decidedBy;
    }
}
