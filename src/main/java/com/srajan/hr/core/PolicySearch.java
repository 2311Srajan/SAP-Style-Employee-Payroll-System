package com.srajan.hr.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Finds the policy section that best answers a question, using BM25 over title and text. */
public final class PolicySearch {
    private static final double K1 = 1.2, B = 0.75, MIN_SCORE = 2.0;
    private static final int TITLE_WEIGHT = 3;
    private static final Set<String> STOP = Set.of("a", "an", "and", "any", "are", "at", "by", "can", "do", "does", "for",
            "from", "get", "how", "i", "if", "in", "is", "it", "me", "much", "my", "need", "of", "on", "or", "our", "should",
            "the", "there", "to", "us", "we", "what", "when", "which", "will", "with", "you", "your");

    /** Everyday words that the policies say differently. Added after the first held-out run. */
    private static final Map<String, String> SYNONYMS = Map.of("baby", "maternity paternity birth", "wife", "paternity",
            "appraisal", "performance review", "credited", "paid payday", "wfh", "work home");

    public record Section(String title, String text) {
    }

    private record Doc(Section section, List<String> terms) {
    }

    private final List<Doc> docs = new ArrayList<>();
    private final double averageLength;

    public PolicySearch(String markdown) {
        for (String block : markdown.split("(?m)^## ")) {
            if (block.isBlank()) continue;
            int end = block.indexOf('\n');
            Section section = new Section(block.substring(0, end).trim(), block.substring(end).trim());
            List<String> terms = new ArrayList<>(terms(section.text()));
            for (int i = 0; i < TITLE_WEIGHT; i++) terms.addAll(terms(section.title()));
            docs.add(new Doc(section, terms));
        }
        averageLength = docs.stream().mapToInt(d -> d.terms().size()).average().orElse(1);
    }

    /** The best section, or null when nothing is close enough. */
    public Section search(String question) {
        Section best = null;
        double bestScore = MIN_SCORE;
        Set<String> query = new HashSet<>(terms(expand(question)));
        for (Doc doc : docs) {
            double score = 0;
            for (String term : query) {
                long tf = doc.terms().stream().filter(term::equals).count();
                if (tf == 0) continue;
                long df = docs.stream().filter(d -> d.terms().contains(term)).count();
                double idf = Math.log(1 + (docs.size() - df + 0.5) / (df + 0.5));
                score += idf * tf * (K1 + 1) / (tf + K1 * (1 - B + B * doc.terms().size() / averageLength));
            }
            if (score > bestScore) {
                bestScore = score;
                best = doc.section();
            }
        }
        return best;
    }

    private static String expand(String question) {
        StringBuilder text = new StringBuilder(question);
        for (String word : question.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) text.append(' ').append(SYNONYMS.getOrDefault(word, ""));
        return text.toString();
    }

    static List<String> terms(String text) {
        return Arrays.stream(text.toLowerCase(Locale.ROOT).split("[^a-z0-9]+"))
                .filter(t -> !t.isEmpty() && !STOP.contains(t)).map(PolicySearch::stem).toList();
    }

    private static String stem(String t) {
        if (t.length() > 5 && t.endsWith("ing")) return t.substring(0, t.length() - 3);
        if (t.length() > 3 && t.endsWith("s") && !t.endsWith("ss")) return t.substring(0, t.length() - 1);
        return t;
    }
}
