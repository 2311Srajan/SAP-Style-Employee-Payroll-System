package com.srajan.hr.core;

import static com.srajan.hr.core.Payroll.rupees;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The only way an agent can reach HR data. Every tool checks who is asking, so a question (or a language model)
 * can never widen access. The viewer always comes from the login, never from the question.
 */
public final class HrTools {
    /** A leave request that nobody has submitted yet. The employee has to confirm it. */
    public record LeaveDraft(String employeeId, LeaveType type, int days) {
    }

    public record Result(String text, boolean denied, String source, LeaveDraft draft) {
        static Result of(String text) {
            return new Result(text, false, null, null);
        }

        static Result denied(String text) {
            return new Result(text, true, null, null);
        }
    }

    private final PeopleGraph graph;
    private final PolicySearch policies;
    private final Employee viewer;

    public HrTools(PeopleGraph graph, PolicySearch policies, String viewerId) {
        this.graph = graph;
        this.policies = policies;
        this.viewer = graph.person(viewerId);
    }

    public Employee viewer() {
        return viewer;
    }

    public PeopleGraph graph() {
        return graph;
    }

    /** Pay is visible to the person and to the People team. Managers can't see it. */
    public Result payslip(String employeeId, int lossOfPayDays) {
        Employee e = graph.person(employeeId);
        if (!isSelf(e) && !viewer.isHr()) return Result.denied("I can't show " + e.name() + "'s pay. Only that person and the People team can see it.");
        if (lossOfPayDays > 30) return Result.of("Loss of pay can be at most 30 days in a month.");
        Payroll.Payslip p = Payroll.payslip(e.basic(), lossOfPayDays);
        String cut = lossOfPayDays == 0 ? "" : ", minus " + rupees(p.lossOfPay()) + " for " + days(lossOfPayDays) + " of loss of pay";
        return Result.of("%s's net pay is %s a month: basic %s + HRA %s + special allowance %s = gross %s, minus PF %s%s."
                .formatted(e.name(), rupees(p.net()), rupees(p.basic()), rupees(p.hra()), rupees(p.special()), rupees(p.gross()),
                        rupees(p.pf()), cut));
    }

    public Result payrollCost(String department) {
        if (!viewer.isHr()) return Result.denied("I can't show payroll totals. Only the People team can see them.");
        List<Employee> group = graph.find(department, null, List.of());
        long gross = group.stream().mapToLong(e -> Payroll.payslip(e.basic(), 0).gross()).sum();
        return Result.of("%s has %s with a total gross payroll of %s a month."
                .formatted(department == null ? "The company" : department, people(group.size()), rupees(gross)));
    }

    /** Leave is visible to the person, their managers and the People team. */
    public Result leaveBalance(String employeeId, LeaveType type) {
        Employee e = graph.person(employeeId);
        if (!isSelf(e) && !viewer.isHr() && !graph.manages(viewer.id(), e.id())) {
            return Result.denied("I can't show " + e.name() + "'s leave. Only that person, their managers and the People team can see it.");
        }
        String who = isSelf(e) ? "You have" : e.name() + " has";
        if (type != null) return Result.of("%s %s of %s leave left.".formatted(who, days(e.balance(type)), type.label()));
        return Result.of("%s %s of casual, %s of sick and %s of earned leave left."
                .formatted(who, days(e.casual()), days(e.sick()), days(e.earned())));
    }

    /** Prepares a request for the viewer only. Nothing is saved until they confirm. */
    public Result draftLeave(LeaveType type, int days) {
        if (days < 1) return Result.of("Tell me how many days you need.");
        int left = viewer.balance(type);
        if (days > left) {
            return Result.of("You asked for %s but have only %s of %s leave left, so I did not draft a request. The other %s would be loss of pay."
                    .formatted(days(days), days(left), type.label(), days(days - left)));
        }
        String approver = viewer.managerId() == null ? "the People team" : graph.person(viewer.managerId()).name();
        return new Result("I made a draft for %s of %s leave. Confirm it to send it to %s."
                .formatted(days(days), type.label(), approver), false, null, new LeaveDraft(viewer.id(), type, days));
    }

    public Result reportingLine(String employeeId, boolean whole) {
        Employee e = graph.person(employeeId);
        List<Employee> chain = graph.chain(e.id());
        if (chain.isEmpty()) return Result.of(e.name() + " does not report to anyone.");
        String who = isSelf(e) ? "You report" : e.name() + " reports";
        if (!whole) return Result.of("%s to %s.".formatted(who, describe(chain.get(0))));
        return Result.of("%s to %s.".formatted(who, chain.stream().map(HrTools::describe).collect(Collectors.joining(", then "))));
    }

    public Result team(String employeeId) {
        Employee e = graph.person(employeeId);
        List<Employee> direct = graph.directReports(e.id());
        String who = isSelf(e) ? "you" : e.name();
        if (direct.isEmpty()) return Result.of("Nobody reports to " + who + ".");
        return Result.of("%s to %s: %s. The whole team, including indirect reports, is %s."
                .formatted(direct.size() == 1 ? "1 person reports" : direct.size() + " people report", who, names(direct),
                        people(graph.wholeTeam(e.id()).size())));
    }

    public Result findPeople(String department, String city, List<String> skills) {
        List<Employee> found = graph.find(department, city, skills);
        String filter = (skills.isEmpty() ? "" : " with " + String.join(" and ", skills))
                + (department == null ? "" : " in " + department) + (city == null ? "" : " in " + city);
        if (found.isEmpty()) return Result.of("I found nobody" + filter + ".");
        return Result.of("I found %s%s: %s.".formatted(people(found.size()), filter, names(found)));
    }

    public Result headcount(String department) {
        Map<String, Long> counts = graph.people().stream()
                .collect(Collectors.groupingBy(Employee::department, TreeMap::new, Collectors.counting()));
        if (department != null) return Result.of("%s has %s.".formatted(department, people(counts.getOrDefault(department, 0L))));
        return Result.of("The company has %s: %s.".formatted(people(graph.people().size()),
                counts.entrySet().stream().map(c -> c.getKey() + " " + c.getValue()).collect(Collectors.joining(", "))));
    }

    public Result profiles(List<String> employeeIds) {
        return Result.of(employeeIds.stream().map(graph::person)
                .map(e -> "%s is %s in %s, %s. Skills: %s.".formatted(e.name(), e.title(), e.department(), e.city(), String.join(", ", e.skills())))
                .collect(Collectors.joining(" ")));
    }

    public Result searchPolicy(String question) {
        PolicySearch.Section s = policies.search(question);
        if (s == null) return Result.of("I couldn't find that in the HR policies. Please ask the People team.");
        return new Result(s.text(), false, s.title(), null);
    }

    private boolean isSelf(Employee e) {
        return e.id().equals(viewer.id());
    }

    private static String describe(Employee e) {
        return e.name() + " (" + e.title() + ")";
    }

    private static String names(Collection<Employee> list) {
        return join(list, Employee::name);
    }

    private static String join(Collection<Employee> list, Function<Employee, String> f) {
        return list.stream().map(f).collect(Collectors.joining(", "));
    }

    private static String days(int n) {
        return n == 1 ? "1 day" : n + " days";
    }

    private static String people(long n) {
        return n == 1 ? "1 person" : n + " people";
    }
}
