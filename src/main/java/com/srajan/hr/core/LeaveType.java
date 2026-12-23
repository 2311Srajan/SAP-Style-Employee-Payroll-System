package com.srajan.hr.core;

public enum LeaveType {
    CASUAL, SICK, EARNED;

    public String label() {
        return name().toLowerCase();
    }
}
