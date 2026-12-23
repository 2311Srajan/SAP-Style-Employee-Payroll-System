package com.srajan.hr.data;

import com.srajan.hr.core.EmployeeCsv;
import com.srajan.hr.core.HrTools;
import com.srajan.hr.core.PeopleGraph;
import com.srajan.hr.core.PolicySearch;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/** Loads the sample people on first start and builds the graph from the database for each question. */
@Component
public class HrData implements ApplicationRunner {
    private final EmployeeRepository employees;
    private final PolicySearch policies = new PolicySearch(read("data/policies.md"));

    public HrData(EmployeeRepository employees) {
        this.employees = employees;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (employees.count() == 0) {
            employees.saveAll(EmployeeCsv.parse(read("data/employees.csv")).stream().map(EmployeeEntity::new).toList());
        }
    }

    public PeopleGraph graph() {
        return new PeopleGraph(employees.findAllByOrderById().stream().map(EmployeeEntity::toEmployee).toList());
    }

    public HrTools toolsFor(String viewerId) {
        return new HrTools(graph(), policies, viewerId);
    }

    private static String read(String path) {
        try {
            return new ClassPathResource(path).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
