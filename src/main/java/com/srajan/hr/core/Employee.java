package com.srajan.hr.core;

import java.time.LocalDate;
import java.util.List;

/** One person. {@code basic} is the monthly basic salary in whole rupees. */
public record Employee(String id, String name, String department, String title, String city, String managerId,
                       long basic, LocalDate joined, List<String> skills, int casual, int sick, int earned) {

    public boolean isHr() {
        return department.equals("People");
    }

    public int balance(LeaveType type) {
        return switch (type) {
            case CASUAL -> casual;
            case SICK -> sick;
            case EARNED -> earned;
        };
    }
}
