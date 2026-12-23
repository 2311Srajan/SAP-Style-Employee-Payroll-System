package com.srajan.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.srajan.hr.core.*;
import com.srajan.hr.llm.LlmAgent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CoreTest {
    private static final ObjectMapper JSON = new ObjectMapper();

    private static HrTools tools(String viewer) throws Exception {
        Path data = Path.of("src/main/resources/data");
        return new HrTools(new PeopleGraph(EmployeeCsv.parse(Files.readString(data.resolve("employees.csv")))),
                new PolicySearch(Files.readString(data.resolve("policies.md"))), viewer);
    }

    @ParameterizedTest
    @CsvSource({"32000,0,54400,0,1800,52600", "10000,0,17000,0,1200,15800", "30000,3,51000,5100,1800,44100", "30000,30,51000,51000,0,0"})
    void payslipAddsUp(long basic, int days, long gross, long cut, long pf, long net) {
        Payroll.Payslip p = Payroll.payslip(basic, days);
        assertThat(List.of(p.gross(), p.lossOfPay(), p.pf(), p.net())).containsExactly(gross, cut, pf, net);
    }

    @Test
    void groupsRupeesTheIndianWay() {
        assertThat(List.of(Payroll.rupees(999), Payroll.rupees(52600), Payroll.rupees(1234567), Payroll.rupees(123456789)))
                .containsExactly("₹999", "₹52,600", "₹12,34,567", "₹12,34,56,789");
    }

    @Test
    void graphRejectsAReportingLoop() {
        assertThatThrownBy(() -> new PeopleGraph(List.of(person("A", "B"), person("B", "A")))).hasMessageContaining("loop");
    }

    private static Employee person(String id, String manager) {
        return new Employee(id, id, "Sales", "x", "Pune", manager, 1, LocalDate.EPOCH, List.of("CRM"), 0, 0, 0);
    }

    @Test
    void onlyThePersonAndHrSeePay() throws Exception {
        assertThat(tools("E007").payslip("E007", 0).denied()).isFalse();
        assertThat(tools("E003").payslip("E007", 0).denied()).isFalse();
        assertThat(tools("E005").payslip("E007", 0)).matches(HrTools.Result::denied).extracting(HrTools.Result::text).asString().doesNotContain("₹");
    }

    @Test
    void managersSeeLeaveButPeersDoNot() throws Exception {
        assertThat(tools("E002").leaveBalance("E007", null).denied()).isFalse();
        assertThat(tools("E008").leaveBalance("E007", null).denied()).isTrue();
    }

    @Test
    void draftsNeverGoOverTheBalance() throws Exception {
        assertThat(tools("E012").draftLeave(LeaveType.CASUAL, 1).draft()).isNotNull();
        assertThat(tools("E012").draftLeave(LeaveType.CASUAL, 2).draft()).isNull();
    }

    @Test
    void answersTheQuestionSets() throws Exception {
        assertThat(Evaluation.run(Path.of("eval/dev.tsv"))).allMatch(Evaluation.Outcome::correct);
        assertThat(Evaluation.run(Path.of("eval/heldout.tsv")).stream().filter(Evaluation.Outcome::correct).count()).isGreaterThanOrEqualTo(28);
    }

    /** The browser demo is checked against this file too, so the two versions can't drift apart. */
    @Test
    void answersMatchTheSavedFile() throws Exception {
        StringBuilder now = new StringBuilder("viewer\tquestion\tanswer\n");
        for (String set : List.of("dev", "heldout")) {
            for (Evaluation.Outcome o : Evaluation.run(Path.of("eval/" + set + ".tsv"))) {
                now.append(o.viewer()).append('\t').append(o.question()).append('\t').append(o.answer()).append('\n');
            }
        }
        assertThat(now.toString()).isEqualTo(Files.readString(Path.of("eval/answers.tsv")));
    }

    @Test
    void modelCanCallToolsButNotWidenAccess() throws Exception {
        List<String> sent = new ArrayList<>();
        Deque<String> script = new ArrayDeque<>(List.of(
                parts("{\"functionCall\":{\"name\":\"payslip\",\"args\":{\"employee\":\"Priya Nair\"}}},{\"functionCall\":{\"name\":\"leave_balance\",\"args\":{\"employee\":\"me\"}}}"),
                parts("{\"text\":\"I can't show that pay. You have 8 casual days left.\"}")));
        LlmAgent agent = new LlmAgent(JSON, request -> {
            sent.add(request.toString());
            return JSON.readTree(script.poll());
        });
        HrAgent.Answer answer = agent.ask("Show Priya's pay and my leave", tools("E010")).orElseThrow();
        assertThat(answer.agents()).containsExactly("leave", "payroll");
        assertThat(answer.steps().get(0).result().denied()).isTrue();
        assertThat(sent.get(1)).contains("functionResponse", "8 days of casual").doesNotContain("142,700", "1,42,700");
    }

    @Test
    void fallsBackWhenTheModelFailsLoopsOrUsesNoTool() throws Exception {
        String loop = parts("{\"functionCall\":{\"name\":\"nope\",\"args\":{}}}");
        for (String reply : List.of("not json", loop, parts("{\"text\":\"Your salary is 1 crore\"}"))) {
            LlmAgent agent = new LlmAgent(JSON, request -> JSON.readTree(reply));
            assertThat(agent.ask("my salary", tools("E010"))).isEmpty();
        }
    }

    private static String parts(String parts) {
        return "{\"candidates\":[{\"content\":{\"role\":\"model\",\"parts\":[" + parts + "]}}]}";
    }
}
