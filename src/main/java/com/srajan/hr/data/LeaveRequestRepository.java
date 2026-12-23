package com.srajan.hr.data;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LeaveRequestRepository extends JpaRepository<LeaveRequest, Long> {
    List<LeaveRequest> findByEmployeeIdOrderByIdDesc(String employeeId);

    /** Reads only the owner, so the request itself is first loaded after the employee row is locked. */
    @Query("select r.employeeId from LeaveRequest r where r.id = :id")
    Optional<String> findEmployeeId(@Param("id") long id);
}
