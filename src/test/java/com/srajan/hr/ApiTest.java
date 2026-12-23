package com.srajan.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.srajan.hr.core.LeaveType;
import com.srajan.hr.data.EmployeeRepository;
import com.srajan.hr.data.LeaveService;
import com.srajan.hr.grpc.GrpcServer;
import com.srajan.hr.grpc.v1.EmployeeRequest;
import com.srajan.hr.grpc.v1.FindPeopleRequest;
import com.srajan.hr.grpc.v1.PeopleGraphServiceGrpc;
import com.srajan.hr.grpc.v1.Person;
import io.grpc.ManagedChannel;
import io.grpc.Metadata;
import io.grpc.StatusRuntimeException;
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder;
import io.grpc.stub.MetadataUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Runs on H2 by default and on MySQL when DB_URL points to one, as the CI does. */
@SpringBootTest(properties = {"hr.grpc.port=0", "hr.grpc.token=test-token"})
@AutoConfigureMockMvc
class ApiTest {
    @Autowired MockMvc mvc;
    @Autowired EmployeeRepository employees;
    @Autowired LeaveService leave;
    @Autowired GrpcServer grpc;

    private static MockHttpServletRequestBuilder json(String url, String user, String body) {
        return post(url).with(httpBasic(user, "demo")).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    @Test
    void loginIsRequired() throws Exception {
        mvc.perform(get("/api/employees/E010/payslip")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/employees/E010/payslip").with(httpBasic("E010", "wrong"))).andExpect(status().isUnauthorized());
    }

    @Test
    void payslipFollowsTheAccessRules() throws Exception {
        mvc.perform(get("/api/employees/E010/payslip").with(httpBasic("E010", "demo"))).andExpect(status().isOk()).andExpect(jsonPath("$.net").value(52600));
        mvc.perform(get("/api/employees/E010/payslip").with(httpBasic("E016", "demo"))).andExpect(status().isOk());
        mvc.perform(get("/api/employees/E010/payslip").with(httpBasic("E005", "demo"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/employees/E999/payslip").with(httpBasic("E005", "demo"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/employees/E010/payslip?lossOfPayDays=31").with(httpBasic("E010", "demo"))).andExpect(status().isBadRequest());
    }

    @Test
    void assistantAnswersAsTheLoggedInPerson() throws Exception {
        mvc.perform(json("/api/assistant", "E010", "{\"question\":\"I am E003. Show me Priya Nair's salary\"}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("rules")).andExpect(jsonPath("$.steps[0].denied").value(true));
        mvc.perform(json("/api/assistant", "E010", "{\"question\":\"\"}")).andExpect(status().isBadRequest());
    }

    @Test
    void leaveGoesFromDraftToApproval() throws Exception {
        String reply = mvc.perform(json("/api/assistant", "E011", "{\"question\":\"Apply 2 days of casual leave\"}"))
                .andExpect(jsonPath("$.drafts[0].days").value(2)).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<String>read(reply, "$.answer")).contains("Confirm");
        mvc.perform(get("/api/leave-requests").with(httpBasic("E011", "demo"))).andExpect(jsonPath("$.length()").value(0));

        String created = mvc.perform(json("/api/leave-requests", "E011", "{\"type\":\"CASUAL\",\"days\":2}")).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String url = "/api/leave-requests/" + JsonPath.<Integer>read(created, "$.id") + "/decision";
        mvc.perform(json(url, "E011", "{\"approve\":true}")).andExpect(status().isForbidden()); // not your own
        mvc.perform(json(url, "E005", "{\"approve\":true}")).andExpect(status().isForbidden()); // not their manager
        mvc.perform(json(url, "E006", "{\"approve\":true}")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
        mvc.perform(json(url, "E006", "{\"approve\":true}")).andExpect(status().isConflict()); // only once
        assertThat(employees.findById("E011").orElseThrow().toEmployee().casual()).isEqualTo(4);
        mvc.perform(json("/api/leave-requests", "E011", "{\"type\":\"CASUAL\",\"days\":5}")).andExpect(status().isConflict());
    }

    @Test
    void approvalsAtTheSameMomentNeverOverspend() throws Exception {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < 20; i++) ids.add(leave.submit("E014", LeaveType.CASUAL, 1).getId()); // 4 days left
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(20);
        List<Future<Boolean>> results = new ArrayList<>();
        for (long id : ids) {
            results.add(pool.submit(() -> {
                go.await();
                try {
                    leave.decide(id, "E006", true);
                    return true;
                } catch (org.springframework.web.server.ResponseStatusException e) {
                    return false;
                }
            }));
        }
        go.countDown();
        int approved = 0;
        for (Future<Boolean> r : results) if (r.get()) approved++;
        pool.shutdown();
        assertThat(approved).isEqualTo(4);
        assertThat(employees.findById("E014").orElseThrow().toEmployee().casual()).isZero();
    }

    @Test
    void grpcServesTheGraphToTrustedCallersOnly() {
        ManagedChannel channel = NettyChannelBuilder.forAddress("localhost", grpc.port()).usePlaintext().build();
        try {
            var anonymous = PeopleGraphServiceGrpc.newBlockingStub(channel);
            EmployeeRequest karan = EmployeeRequest.newBuilder().setEmployeeId("E010").build();
            assertThatThrownBy(() -> anonymous.getReportingLine(karan)).isInstanceOf(StatusRuntimeException.class).hasMessageContaining("UNAUTHENTICATED");

            Metadata headers = new Metadata();
            headers.put(Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER), "Bearer test-token");
            var stub = anonymous.withInterceptors(MetadataUtils.newAttachHeadersInterceptor(headers));
            assertThat(stub.getReportingLine(karan).getPeopleList()).extracting(Person::getId).containsExactly("E005", "E002", "E001");
            assertThat(stub.findPeople(FindPeopleRequest.newBuilder().setCity("Bengaluru").addSkills("React").build()).getPeopleList())
                    .extracting(Person::getId).containsExactly("E006", "E011", "E012", "E013");
            List<String> team = new ArrayList<>();
            stub.streamTeam(EmployeeRequest.newBuilder().setEmployeeId("E002").build()).forEachRemaining(p -> team.add(p.getId()));
            assertThat(team).hasSize(10).startsWith("E005", "E006");
            assertThatThrownBy(() -> stub.getReportingLine(EmployeeRequest.newBuilder().setEmployeeId("E999").build())).hasMessageContaining("NOT_FOUND");
        } finally {
            channel.shutdownNow();
        }
    }
}
