package com.srajan.hr.data;

import com.srajan.hr.core.Employee;
import com.srajan.hr.core.LeaveType;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.List;

@Entity
@Table(name = "employees")
public class EmployeeEntity {
    @Id
    private String id;
    private String name;
    private String department;
    private String title;
    private String city;
    private String managerId;
    private long basic;
    private LocalDate joined;
    private String skills;
    private int casual;
    private int sick;
    private int earned;

    protected EmployeeEntity() {
    }

    public EmployeeEntity(Employee e) {
        id = e.id();
        name = e.name();
        department = e.department();
        title = e.title();
        city = e.city();
        managerId = e.managerId();
        basic = e.basic();
        joined = e.joined();
        skills = String.join(";", e.skills());
        casual = e.casual();
        sick = e.sick();
        earned = e.earned();
    }

    public Employee toEmployee() {
        return new Employee(id, name, department, title, city, managerId, basic, joined, List.of(skills.split(";")), casual, sick, earned);
    }

    /** Takes days off a balance, or returns false and changes nothing when there are too few. */
    public boolean useLeave(LeaveType type, int days) {
        if (toEmployee().balance(type) < days) return false;
        switch (type) {
            case CASUAL -> casual -= days;
            case SICK -> sick -= days;
            case EARNED -> earned -= days;
        }
        return true;
    }
}
