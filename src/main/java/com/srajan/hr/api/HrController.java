package com.srajan.hr.api;

import com.srajan.hr.core.Employee;
import com.srajan.hr.core.LeaveType;
import com.srajan.hr.core.Payroll;
import com.srajan.hr.core.PeopleGraph;
import com.srajan.hr.data.HrData;
import com.srajan.hr.data.LeaveRequest;
import com.srajan.hr.data.LeaveService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.security.Principal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
public class HrController {
    public record NewLeave(@NotNull LeaveType type, @Min(1) @Max(30) int days) {
    }

    public record Decision(@NotNull Boolean approve) {
    }

    private final HrData data;
    private final LeaveService leave;

    public HrController(HrData data, LeaveService leave) {
        this.data = data;
        this.leave = leave;
    }

    @GetMapping("/employees/{id}/payslip")
    public Payroll.Payslip payslip(@PathVariable String id, @RequestParam(defaultValue = "0") int lossOfPayDays, Principal user) {
        PeopleGraph graph = data.graph();
        // Answer the same way for "not yours" and "does not exist", so IDs can't be guessed.
        boolean known = graph.people().stream().map(Employee::id).anyMatch(id::equals);
        if (!known || (!id.equals(user.getName()) && !graph.person(user.getName()).isHr())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        if (lossOfPayDays < 0 || lossOfPayDays > 30) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return Payroll.payslip(graph.person(id).basic(), lossOfPayDays);
    }

    @GetMapping("/leave-requests")
    public List<LeaveRequest> mine(Principal user) {
        return leave.of(user.getName());
    }

    /** The confirm step: an employee submits their own request. */
    @PostMapping("/leave-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public LeaveRequest submit(@Valid @RequestBody NewLeave body, Principal user) {
        return leave.submit(user.getName(), body.type(), body.days());
    }

    @PostMapping("/leave-requests/{id}/decision")
    public LeaveRequest decide(@PathVariable long id, @Valid @RequestBody Decision body, Principal user) {
        return leave.decide(id, user.getName(), body.approve());
    }
}
