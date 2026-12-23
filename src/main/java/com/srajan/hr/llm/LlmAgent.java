package com.srajan.hr.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.srajan.hr.core.Employee;
import com.srajan.hr.core.HrAgent;
import com.srajan.hr.core.HrTools;
import com.srajan.hr.core.LeaveType;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Gemini chooses the tools and writes the answer. The tools are the same ones the rule-based agent uses, with the
 * same access checks, so a prompt can't reach data that the logged-in person may not see. Returns empty when the
 * model fails or never finishes, and the caller then uses the rules.
 */
public class LlmAgent {
    private static final Logger log = LoggerFactory.getLogger(LlmAgent.class);
    private static final int MAX_ROUNDS = 4;
    private static final String PROMPT = """
            You are the HR assistant of a company. Answer in the language of the question, in at most four sentences.
            Call a tool for every fact about pay, leave, people or policy. Use only what the tools return.
            Never guess or calculate a figure yourself. If a tool refuses, say so and do not try to get around it.
            A leave draft is not submitted yet: tell the person to confirm it.""";
    private static final String TOOLS = """
            [{"name":"payslip","description":"Monthly pay breakdown of one person.","parameters":{"type":"OBJECT","properties":{"employee":{"type":"STRING","description":"Full name, or me"},"loss_of_pay_days":{"type":"INTEGER"}},"required":["employee"]}},
             {"name":"payroll_cost","description":"Total monthly gross payroll of a department or the whole company.","parameters":{"type":"OBJECT","properties":{"department":{"type":"STRING"}}}},
             {"name":"leave_balance","description":"Leave left for one person.","parameters":{"type":"OBJECT","properties":{"employee":{"type":"STRING","description":"Full name, or me"}},"required":["employee"]}},
             {"name":"draft_leave","description":"Draft a leave request for the person who is asking.","parameters":{"type":"OBJECT","properties":{"type":{"type":"STRING","enum":["CASUAL","SICK","EARNED"]},"days":{"type":"INTEGER"}},"required":["type","days"]}},
             {"name":"reporting_line","description":"Managers above a person, up to the top.","parameters":{"type":"OBJECT","properties":{"employee":{"type":"STRING","description":"Full name, or me"}},"required":["employee"]}},
             {"name":"team","description":"People who report to a person.","parameters":{"type":"OBJECT","properties":{"employee":{"type":"STRING","description":"Full name, or me"}},"required":["employee"]}},
             {"name":"find_people","description":"People by skill, department or city.","parameters":{"type":"OBJECT","properties":{"department":{"type":"STRING"},"city":{"type":"STRING"},"skill":{"type":"STRING"}}}},
             {"name":"headcount","description":"Number of people in a department or the company.","parameters":{"type":"OBJECT","properties":{"department":{"type":"STRING"}}}},
             {"name":"search_policy","description":"Search the HR policies.","parameters":{"type":"OBJECT","properties":{"question":{"type":"STRING"}},"required":["question"]}}]""";

    private final ObjectMapper json;
    private final GeminiClient gemini;

    public LlmAgent(ObjectMapper json, GeminiClient gemini) {
        this.json = json;
        this.gemini = gemini;
    }

    public Optional<HrAgent.Answer> ask(String question, HrTools tools) {
        try {
            ObjectNode request = json.createObjectNode();
            request.putObject("systemInstruction").putArray("parts").addObject().put("text", PROMPT);
            request.putArray("tools").addObject().set("functionDeclarations", json.readTree(TOOLS));
            ArrayNode contents = request.putArray("contents");
            contents.addObject().put("role", "user").putArray("parts").addObject().put("text", question);

            List<HrAgent.Step> steps = new ArrayList<>();
            for (int round = 0; round < MAX_ROUNDS; round++) {
                JsonNode content = gemini.generate(request).at("/candidates/0/content");
                StringBuilder text = new StringBuilder();
                ArrayNode replies = json.createArrayNode();
                for (JsonNode part : content.path("parts")) {
                    if (part.has("functionCall")) {
                        JsonNode call = part.get("functionCall");
                        HrAgent.Step step = run(call.path("name").asText(), call.path("args"), tools);
                        steps.add(step);
                        ObjectNode reply = replies.addObject().putObject("functionResponse").put("name", call.path("name").asText());
                        if (call.has("id")) reply.set("id", call.get("id"));
                        reply.putObject("response").put("result", step.result().text()).put("refused", step.result().denied());
                    } else if (!part.path("thought").asBoolean()) {
                        text.append(part.path("text").asText());
                    }
                }
                if (replies.isEmpty()) {
                    // An answer without a single tool call has no source, so the rules answer instead.
                    if (text.toString().isBlank() || steps.isEmpty()) return Optional.empty();
                    return Optional.of(new HrAgent.Answer(text.toString().trim(), steps));
                }
                contents.add(content);
                contents.addObject().put("role", "user").set("parts", replies);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.warn("Gemini failed, using the rules instead: {}", e.getMessage());
        }
        return Optional.empty();
    }

    private HrAgent.Step run(String tool, JsonNode args, HrTools tools) {
        try {
            return switch (tool) {
                case "payslip" -> step("payroll", tool, tools.payslip(employee(args, tools), Math.max(0, args.path("loss_of_pay_days").asInt())));
                case "payroll_cost" -> step("payroll", tool, tools.payrollCost(known(text(args, "department"), tools.graph().people().stream().map(Employee::department).toList())));
                case "leave_balance" -> step("leave", tool, tools.leaveBalance(employee(args, tools), null));
                case "draft_leave" -> step("leave", tool, tools.draftLeave(LeaveType.valueOf(args.path("type").asText().toUpperCase(Locale.ROOT)), args.path("days").asInt()));
                case "reporting_line" -> step("people", tool, tools.reportingLine(employee(args, tools), true));
                case "team" -> step("people", tool, tools.team(employee(args, tools)));
                case "find_people" -> step("people", tool, find(args, tools));
                case "headcount" -> step("people", tool, tools.headcount(known(text(args, "department"), tools.graph().people().stream().map(Employee::department).toList())));
                case "search_policy" -> step("policy", tool, tools.searchPolicy(args.path("question").asText()));
                default -> throw new IllegalArgumentException("Unknown tool " + tool);
            };
        } catch (IllegalArgumentException e) {
            return step("supervisor", tool, new HrTools.Result("Error: " + e.getMessage(), false, null, null));
        }
    }

    private static HrTools.Result find(JsonNode args, HrTools tools) {
        List<Employee> all = List.copyOf(tools.graph().people());
        String skill = known(text(args, "skill"), all.stream().flatMap(e -> e.skills().stream()).toList());
        return tools.findPeople(known(text(args, "department"), all.stream().map(Employee::department).toList()),
                known(text(args, "city"), all.stream().map(Employee::city).toList()), skill == null ? List.of() : List.of(skill));
    }

    private static String employee(JsonNode args, HrTools tools) {
        String name = args.path("employee").asText();
        if (name.equalsIgnoreCase("me")) return tools.viewer().id();
        List<Employee> found = tools.graph().people().stream().filter(e -> e.name().equalsIgnoreCase(name)).toList();
        if (found.size() != 1) throw new IllegalArgumentException("No single employee is called " + name + ". Use a full name.");
        return found.get(0).id();
    }

    private static String text(JsonNode args, String field) {
        String value = args.path(field).asText();
        return value.isBlank() ? null : value;
    }

    /** Returns the stored spelling. An unknown value is an error, so it can't silently widen a search. */
    private static String known(String value, List<String> values) {
        if (value == null) return null;
        return values.stream().filter(value::equalsIgnoreCase).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown value " + value));
    }

    private static HrAgent.Step step(String agent, String tool, HrTools.Result result) {
        return new HrAgent.Step(agent, tool, result);
    }
}
