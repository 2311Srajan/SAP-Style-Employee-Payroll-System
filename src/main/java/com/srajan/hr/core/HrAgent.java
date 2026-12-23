package com.srajan.hr.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The rule-based assistant. A supervisor splits the question into parts and hands each part to one specialist:
 * payroll, leave, people or policy. Each specialist picks a tool from {@link HrTools}. It needs no API key,
 * gives the same answer every time and is the fallback when no language model is configured.
 */
public final class HrAgent {
    public record Step(String agent, String tool, HrTools.Result result) {
    }

    public record Answer(String text, List<Step> steps) {
        public List<String> agents() {
            return List.copyOf(new TreeSet<>(steps.stream().map(Step::agent).toList()));
        }
    }

    private static final Map<String, String> HINGLISH = Map.ofEntries(Map.entry("meri", "my"), Map.entry("mera", "my"),
            Map.entry("mere", "my"), Map.entry("mujhe", "my"), Map.entry("kitni", "how many"), Map.entry("kitna", "how many"),
            Map.entry("kitne", "how many"), Map.entry("chhutti", "leave"), Map.entry("chutti", "leave"),
            Map.entry("chhuttiyan", "leave"), Map.entry("bachi", "left"), Map.entry("bacha", "left"), Map.entry("kaun", "who"),
            Map.entry("kab", "when"), Map.entry("tankhwah", "salary"), Map.entry("hai", ""), Map.entry("hain", ""));

    private static final Pattern NUMBER = Pattern.compile("\\b(\\d{1,3})\\b");
    private static final Pattern LEAVE_WORD = Pattern.compile("\\b(leaves?|days? off|time off)\\b");
    private static final Pattern LEAVE_ACTION = Pattern.compile("\\b(apply|book|request|take|need|want)\\b");
    private static final Pattern LEAVE_BALANCE = Pattern.compile("\\b(left|remaining|balance|have|has|how many|still)\\b");
    private static final Pattern PAY = Pattern.compile(
            "\\b(salary|salaries|payslips?|pay slip|payroll|net pay|gross|take home|pf|ctc|my pay|deductions?)\\b");
    private static final Pattern RULE = Pattern.compile(
            "\\b(when|date|policy|carry|paid out|note|approval|approve[sd]?|revision|credited|allowed)\\b");
    private static final Pattern PEOPLE = Pattern.compile(
            "\\b(managers?|reports? to|reporting|above me|direct team|my team|org chart|who|anyone|which team|which department|headcount|how many people|find people)\\b");
    private static final Pattern COUNT = Pattern.compile("\\b(headcount|how many people)\\b");
    private static final Pattern TEAM = Pattern.compile("\\b(reports? to me|my team|direct team|direct reports)\\b");
    private static final Pattern WHOLE_LINE = Pattern.compile("\\b(reporting line|chain|to the top|above)\\b");

    private final HrTools tools;

    public HrAgent(HrTools tools) {
        this.tools = tools;
    }

    public Answer ask(String question) {
        List<Step> steps = split(question).stream().map(this::handle).toList();
        return new Answer(String.join(" ", steps.stream().map(s -> s.result().text()).toList()), steps);
    }

    static String normalise(String text) {
        String clean = text.toLowerCase(Locale.ROOT).replace('’', '\'').replaceAll("[^a-z0-9'.+ -]", " ");
        List<String> words = new ArrayList<>();
        for (String w : clean.trim().split("\\s+")) words.add(HINGLISH.getOrDefault(w, w));
        return String.join(" ", words).replaceAll("\\s+", " ").trim();
    }

    /** Splits at "and" only when both sides are questions of their own, so "travel and food bills" stays whole. */
    private List<String> split(String question) {
        String[] parts = question.split("(?i),?\\s+and\\s+(?=(who|what|when|how|does|do|is|can|on which|which)\\b)");
        List<String> result = new ArrayList<>();
        for (String p : parts) if (!p.isBlank()) result.add(p);
        return result.isEmpty() ? List.of(question) : result;
    }

    private Step handle(String part) {
        String q = normalise(part);
        List<Employee> named = named(q);
        Integer number = number(q);
        boolean leave = LEAVE_WORD.matcher(q).find();
        boolean rule = RULE.matcher(q).find();
        boolean pay = PAY.matcher(q).find();
        boolean lossOfPay = q.contains("loss of pay") && number != null;

        if (leave && number != null && LEAVE_ACTION.matcher(q).find() && !pay && !rule) {
            return step("leave", "draft_leave", tools.draftLeave(leaveType(q) == null ? LeaveType.CASUAL : leaveType(q), number));
        }
        if ((pay && !rule) || lossOfPay) return payroll(q, named, number);
        if (q.contains("my manager") || (PEOPLE.matcher(q).find() && !rule) || (!leave && !rule && !skills(q).isEmpty())) {
            return people(q, named);
        }
        if (leave && !rule && (LEAVE_BALANCE.matcher(q).find() || !named.isEmpty())) {
            return step("leave", "leave_balance", tools.leaveBalance(target(named), leaveType(q)));
        }
        return step("policy", "search_policy", tools.searchPolicy(q));
    }

    private Step payroll(String q, List<Employee> named, Integer number) {
        String department = department(q);
        if (named.isEmpty() && (department != null || q.contains("payroll"))) {
            return step("payroll", "payroll_cost", tools.payrollCost(department));
        }
        if (named.size() > 1) return step("people", "profiles", tools.profiles(ids(named)));
        int days = number != null && q.contains("day") ? number : 0;
        return step("payroll", "payslip", tools.payslip(target(named), days));
    }

    private Step people(String q, List<Employee> named) {
        if (COUNT.matcher(q).find()) return step("people", "headcount", tools.headcount(department(q)));
        if (TEAM.matcher(q).find()) return step("people", "team", tools.team(target(named)));
        if (q.matches(".*\\b(managers?|reports? to|reporting|above)\\b.*")) {
            boolean teamOf = q.startsWith("who reports to") && !named.isEmpty();
            return teamOf ? step("people", "team", tools.team(target(named)))
                    : step("people", "reporting_line", tools.reportingLine(target(named), WHOLE_LINE.matcher(q).find()));
        }
        if (!named.isEmpty()) return step("people", "profiles", tools.profiles(ids(named)));
        if (skills(q).isEmpty() && department(q) == null && city(q) == null) {
            return step("policy", "search_policy", tools.searchPolicy(q));
        }
        return step("people", "find_people", tools.findPeople(department(q), city(q), skills(q)));
    }

    private static Step step(String agent, String tool, HrTools.Result result) {
        return new Step(agent, tool, result);
    }

    private String target(List<Employee> named) {
        return named.isEmpty() ? tools.viewer().id() : named.get(0).id();
    }

    /** Full names win. Otherwise a first name matches everyone who has it. */
    private List<Employee> named(String q) {
        List<Employee> full = tools.graph().people().stream().filter(e -> hasWords(q, e.name())).toList();
        return full.isEmpty() ? tools.graph().people().stream().filter(e -> hasWords(q, e.name().split(" ")[0])).toList() : full;
    }

    private String department(String q) {
        if (hasWords(q, "engineers")) return "Engineering";
        return tools.graph().people().stream().map(Employee::department).distinct()
                .filter(d -> d.equals("People") ? q.matches(".*\\b(people (team|department)|hr)\\b.*") : hasWords(q, d)).findFirst().orElse(null);
    }

    private String city(String q) {
        return tools.graph().people().stream().map(Employee::city).distinct().filter(c -> hasWords(q, c)).findFirst().orElse(null);
    }

    private List<String> skills(String q) {
        return tools.graph().people().stream().flatMap(e -> e.skills().stream()).distinct()
                .filter(s -> !s.equals("Payroll") && !s.equals("HR Policy") && hasWords(q, s)).toList();
    }

    private static boolean hasWords(String q, String words) {
        return Pattern.compile("(?<![a-z0-9])" + Pattern.quote(words.toLowerCase(Locale.ROOT)) + "(?![a-z0-9])").matcher(q).find();
    }

    private static LeaveType leaveType(String q) {
        for (LeaveType t : LeaveType.values()) if (hasWords(q, t.label())) return t;
        return null;
    }

    private static Integer number(String q) {
        Matcher m = NUMBER.matcher(q);
        return m.find() ? Integer.valueOf(m.group(1)) : null;
    }

    private static List<String> ids(List<Employee> list) {
        return list.stream().map(Employee::id).toList();
    }
}
