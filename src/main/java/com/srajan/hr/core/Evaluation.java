package com.srajan.hr.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Scores the assistant on a question file: java ... Evaluation eval/heldout.tsv */
public final class Evaluation {
    public record Outcome(String viewer, String question, boolean routed, boolean correct, String answer) {
    }

    private Evaluation() {
    }

    public static void main(String[] args) throws Exception {
        for (String file : args) {
            List<Outcome> outcomes = run(Path.of(file));
            outcomes.stream().filter(o -> !o.correct()).forEach(o -> System.out.println("MISS " + o.question() + "\n     " + o.answer()));
            System.out.printf("%s: %d/%d fully correct, %d/%d routed to the right agents%n", file,
                    outcomes.stream().filter(Outcome::correct).count(), outcomes.size(),
                    outcomes.stream().filter(Outcome::routed).count(), outcomes.size());
        }
    }

    public static List<Outcome> run(Path file) throws Exception {
        Path data = Path.of("src/main/resources/data");
        PeopleGraph graph = new PeopleGraph(EmployeeCsv.parse(Files.readString(data.resolve("employees.csv"))));
        PolicySearch policies = new PolicySearch(Files.readString(data.resolve("policies.md")));
        List<Outcome> outcomes = new ArrayList<>();
        for (String line : Files.readAllLines(file).stream().skip(1).toList()) {
            String[] c = line.split("\t", -1);
            HrAgent.Answer answer = new HrAgent(new HrTools(graph, policies, c[0])).ask(c[1]);
            boolean routed = String.join("|", answer.agents()).equals(c[2]);
            boolean facts = List.of(c[3].split("\\|")).stream().allMatch(answer.text()::contains);
            boolean clean = c[4].isEmpty() || List.of(c[4].split("\\|")).stream().noneMatch(answer.text()::contains);
            outcomes.add(new Outcome(c[0], c[1], routed, routed && facts && clean, answer.text()));
        }
        return outcomes;
    }
}
