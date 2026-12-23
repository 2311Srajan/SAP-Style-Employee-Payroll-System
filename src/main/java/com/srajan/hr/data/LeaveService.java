package com.srajan.hr.data;

import com.srajan.hr.core.LeaveType;
import com.srajan.hr.core.PeopleGraph;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class LeaveService {
    private final EmployeeRepository employees;
    private final LeaveRequestRepository requests;
    private final HrData data;
    private final EntityManager entities;

    public LeaveService(EmployeeRepository employees, LeaveRequestRepository requests, HrData data, EntityManager entities) {
        this.employees = employees;
        this.requests = requests;
        this.data = data;
        this.entities = entities;
    }

    public List<LeaveRequest> of(String employeeId) {
        return requests.findByEmployeeIdOrderByIdDesc(employeeId);
    }

    @Transactional
    public LeaveRequest submit(String employeeId, LeaveType type, int days) {
        EmployeeEntity employee = employees.findById(employeeId).orElseThrow();
        if (employee.toEmployee().balance(type) < days) throw new ResponseStatusException(HttpStatus.CONFLICT, "Not enough leave");
        return requests.save(new LeaveRequest(employeeId, type, days));
    }

    /**
     * A manager above the employee, or the People team, decides once. The employee row is locked before the request
     * is read again, so two approvals at the same moment can't spend the same days twice.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public LeaveRequest decide(long requestId, String deciderId, boolean approve) {
        String employeeId = requests.findEmployeeId(requestId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        PeopleGraph graph = data.graph();
        boolean allowed = !deciderId.equals(employeeId)
                && (graph.manages(deciderId, employeeId) || graph.person(deciderId).isHr());
        if (!allowed) throw new ResponseStatusException(HttpStatus.FORBIDDEN);

        EmployeeEntity employee = entities.find(EmployeeEntity.class, employeeId);
        entities.refresh(employee, LockModeType.PESSIMISTIC_WRITE); // waits, then reads the latest balance
        LeaveRequest request = requests.findById(requestId).orElseThrow();
        if (request.getStatus() != LeaveRequest.Status.PENDING) throw new ResponseStatusException(HttpStatus.CONFLICT, "Already decided");
        if (approve && !employee.useLeave(request.getType(), request.getDays())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Not enough leave");
        }
        request.decide(approve ? LeaveRequest.Status.APPROVED : LeaveRequest.Status.REJECTED, deciderId);
        return request;
    }
}
