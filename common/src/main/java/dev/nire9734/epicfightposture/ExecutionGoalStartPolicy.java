package dev.nire9734.epicfightposture;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** Pure, fail-open authorization for NEW native attack goals; no continuation/stop permission. */
final class ExecutionGoalStartPolicy {
    record ClassStamp(String name, String hash) {}
    record Rule(ClassStamp actor, ClassStamp stateOwner, List<ClassStamp> goalChain) {
        Rule { goalChain = List.copyOf(goalChain); }
    }

    static boolean suppress(boolean protectedOwner, boolean running, boolean registeredOwner,
                            boolean exactRule, int entry, int state) {
        // Explicitly distinguish an idle -> ordinary attack from a running/continuation goal.
        return protectedOwner && !running && registeredOwner && exactRule && entry == 0 && state == 0;
    }

    static boolean matches(Rule rule, ClassStamp actor, ClassStamp stateOwner, List<ClassStamp> goalChain) {
        return rule.actor.equals(actor) && rule.stateOwner.equals(stateOwner) && rule.goalChain.equals(goalChain);
    }

    static List<Rule> parse(Reader input) throws IOException {
        var rows = new ArrayList<Rule>();
        var seen = new HashSet<Rule>();
        BufferedReader reader = new BufferedReader(input);
        for (String line; (line = reader.readLine()) != null;) {
            line = line.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] parts = line.split("\\s+");
            if (parts.length != 3 || rows.size() >= 512) return List.of();
            ClassStamp actor = stamp(parts[0]), stateOwner = stamp(parts[1]);
            String[] chain = parts[2].split(",", -1);
            if (actor == null || stateOwner == null || chain.length == 0 || chain.length > 6) return List.of();
            var goals = new ArrayList<ClassStamp>();
            var names = new HashSet<String>();
            for (String item : chain) {
                ClassStamp g = stamp(item);
                if (g == null || !names.add(g.name)) return List.of();
                goals.add(g);
            }
            var rule = new Rule(actor, stateOwner, goals);
            if (!seen.add(rule)) return List.of();
            rows.add(rule);
        }
        return List.copyOf(rows);
    }

    private static ClassStamp stamp(String input) {
        String[] pair = input.split("@", -1);
        if (pair.length != 2 || !pair[0].matches("[a-zA-Z_$][a-zA-Z0-9_$.]+")
                || !pair[1].matches("[0-9a-f]{64}")) return null;
        return new ClassStamp(pair[0], pair[1]);
    }

    private ExecutionGoalStartPolicy() {}
}
