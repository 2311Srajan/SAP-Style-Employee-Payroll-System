package com.srajan.hr.grpc;

import com.srajan.hr.core.Employee;
import com.srajan.hr.data.HrData;
import com.srajan.hr.grpc.v1.EmployeeRequest;
import com.srajan.hr.grpc.v1.FindPeopleRequest;
import com.srajan.hr.grpc.v1.PeopleGraphServiceGrpc;
import com.srajan.hr.grpc.v1.PeopleReply;
import com.srajan.hr.grpc.v1.Person;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import java.util.List;
import java.util.function.Supplier;

/** Serves the people graph to other services. Pay and leave are not part of the contract. */
class PeopleGraphGrpc extends PeopleGraphServiceGrpc.PeopleGraphServiceImplBase {
    private final HrData data;

    PeopleGraphGrpc(HrData data) {
        this.data = data;
    }

    @Override
    public void getReportingLine(EmployeeRequest request, StreamObserver<PeopleReply> out) {
        reply(out, () -> data.graph().chain(request.getEmployeeId()));
    }

    @Override
    public void findPeople(FindPeopleRequest request, StreamObserver<PeopleReply> out) {
        reply(out, () -> data.graph().find(blankToNull(request.getDepartment()), blankToNull(request.getCity()), request.getSkillsList()));
    }

    @Override
    public void streamTeam(EmployeeRequest request, StreamObserver<Person> out) {
        try {
            data.graph().wholeTeam(request.getEmployeeId()).forEach(e -> out.onNext(person(e)));
            out.onCompleted();
        } catch (IllegalArgumentException e) {
            out.onError(Status.NOT_FOUND.withDescription(e.getMessage()).asRuntimeException());
        }
    }

    private static void reply(StreamObserver<PeopleReply> out, Supplier<List<Employee>> find) {
        try {
            out.onNext(PeopleReply.newBuilder().addAllPeople(find.get().stream().map(PeopleGraphGrpc::person).toList()).build());
            out.onCompleted();
        } catch (IllegalArgumentException e) {
            out.onError(Status.NOT_FOUND.withDescription(e.getMessage()).asRuntimeException());
        }
    }

    private static Person person(Employee e) {
        return Person.newBuilder().setId(e.id()).setName(e.name()).setTitle(e.title()).setDepartment(e.department())
                .setCity(e.city()).addAllSkills(e.skills()).build();
    }

    private static String blankToNull(String s) {
        return s.isBlank() ? null : s;
    }
}
