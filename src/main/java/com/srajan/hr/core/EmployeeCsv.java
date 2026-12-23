package com.srajan.hr.core;

import java.time.LocalDate;
import java.util.List;

/** Reads the sample data file. Values never contain commas; skills are separated by semicolons. */
public final class EmployeeCsv {
    private EmployeeCsv() {
    }

    public static List<Employee> parse(String csv) {
        return csv.lines().skip(1).filter(line -> !line.isBlank()).map(EmployeeCsv::row).toList();
    }

    private static Employee row(String line) {
        String[] c = line.split(",", -1);
        return new Employee(c[0], c[1], c[2], c[3], c[4], c[5].isEmpty() ? null : c[5], Long.parseLong(c[6]),
                LocalDate.parse(c[7]), List.of(c[8].split(";")),
                Integer.parseInt(c[9]), Integer.parseInt(c[10]), Integer.parseInt(c[11]));
    }
}
