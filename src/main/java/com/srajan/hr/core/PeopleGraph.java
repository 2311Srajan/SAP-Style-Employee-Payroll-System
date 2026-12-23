package com.srajan.hr.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A small knowledge graph. Nodes are people, departments, cities and skills. Edges are typed:
 * REPORTS_TO, WORKS_IN, LOCATED_IN and HAS_SKILL.
 */
public final class PeopleGraph {
    public enum Relation { REPORTS_TO, WORKS_IN, LOCATED_IN, HAS_SKILL }

    public record Edge(String from, Relation relation, String to) {
    }

    private final Map<String, Employee> people = new LinkedHashMap<>();
    private final Map<String, List<Edge>> out = new LinkedHashMap<>();
    private final Map<String, List<Edge>> in = new LinkedHashMap<>();

    public PeopleGraph(Collection<Employee> employees) {
        employees.forEach(e -> people.put(e.id(), e));
        for (Employee e : employees) {
            if (e.managerId() != null) {
                if (!people.containsKey(e.managerId())) throw new IllegalArgumentException("Unknown manager " + e.managerId());
                add(e.id(), Relation.REPORTS_TO, e.managerId());
            }
            add(e.id(), Relation.WORKS_IN, "dept:" + e.department());
            add(e.id(), Relation.LOCATED_IN, "city:" + e.city());
            e.skills().forEach(s -> add(e.id(), Relation.HAS_SKILL, "skill:" + s));
        }
        people.keySet().forEach(this::chain); // fails fast on a reporting loop
    }

    private void add(String from, Relation relation, String to) {
        Edge edge = new Edge(from, relation, to);
        out.computeIfAbsent(from, k -> new ArrayList<>()).add(edge);
        in.computeIfAbsent(to, k -> new ArrayList<>()).add(edge);
    }

    public Collection<Employee> people() {
        return people.values();
    }

    public Employee person(String id) {
        Employee e = people.get(id);
        if (e == null) throw new IllegalArgumentException("Unknown employee " + id);
        return e;
    }

    public List<Edge> edges() {
        return out.values().stream().flatMap(List::stream).toList();
    }

    /** Managers from the direct one to the top. */
    public List<Employee> chain(String id) {
        Set<String> seen = new LinkedHashSet<>();
        String current = person(id).managerId();
        while (current != null) {
            if (current.equals(id) || !seen.add(current)) throw new IllegalArgumentException("Reporting loop at " + current);
            current = person(current).managerId();
        }
        return seen.stream().map(this::person).toList();
    }

    public List<Employee> directReports(String id) {
        person(id);
        return linkedTo(id, Relation.REPORTS_TO);
    }

    /** Everyone below a person, nearest levels first. */
    public List<Employee> wholeTeam(String id) {
        List<Employee> result = new ArrayList<>();
        Deque<String> queue = new ArrayDeque<>(List.of(id));
        while (!queue.isEmpty()) {
            for (Employee e : directReports(queue.poll())) {
                result.add(e);
                queue.add(e.id());
            }
        }
        return result;
    }

    public boolean manages(String managerId, String employeeId) {
        return chain(employeeId).stream().anyMatch(e -> e.id().equals(managerId));
    }

    /** People who match every filter that is not null. */
    public List<Employee> find(String department, String city, List<String> skills) {
        Set<Employee> result = new LinkedHashSet<>(people.values());
        if (department != null) result.retainAll(linkedTo("dept:" + department, Relation.WORKS_IN));
        if (city != null) result.retainAll(linkedTo("city:" + city, Relation.LOCATED_IN));
        for (String skill : skills) result.retainAll(linkedTo("skill:" + skill, Relation.HAS_SKILL));
        return List.copyOf(result);
    }

    private List<Employee> linkedTo(String node, Relation relation) {
        return in.getOrDefault(node, List.of()).stream().filter(e -> e.relation() == relation)
                .map(e -> people.get(e.from())).toList();
    }
}
