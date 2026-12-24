package nsu.hoi.xml.application.parsing;

import nsu.hoi.xml.application.domain.FamilyLink;
import nsu.hoi.xml.application.domain.Gender;
import nsu.hoi.xml.application.domain.Reference;
import nsu.hoi.xml.application.domain.Relation;

import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.Set;

public final class TemporaryRecord {
    private final int line;
    private final Set<String> ids = new LinkedHashSet<>();
    private final Set<String> firstNames = new LinkedHashSet<>();
    private final Set<String> lastNames = new LinkedHashSet<>();
    private final Set<String> fullNames = new LinkedHashSet<>();
    private final Set<Gender> genders = new LinkedHashSet<>();
    private final EnumMap<Relation, Set<FamilyLink>> links = new EnumMap<>(Relation.class);
    private final EnumMap<Relation, Set<Integer>> counts = new EnumMap<>(Relation.class);
    private boolean explicitlyWithoutSpouse;

    public TemporaryRecord(int line) {
        this.line = line;
    }

    public int line() { return line; }
    public Set<String> ids() { return Collections.unmodifiableSet(ids); }
    public Set<String> firstNames() { return Collections.unmodifiableSet(firstNames); }
    public Set<String> lastNames() { return Collections.unmodifiableSet(lastNames); }
    public Set<String> fullNames() { return Collections.unmodifiableSet(fullNames); }
    public Set<Gender> genders() { return Collections.unmodifiableSet(genders); }
    public boolean explicitlyWithoutSpouse() { return explicitlyWithoutSpouse; }

    public void addId(String value) { addText(ids, value); }
    public void addFirstName(String value) { addText(firstNames, value); }
    public void addLastName(String value) { addText(lastNames, value); }
    public void addFullName(String value) { addText(fullNames, value); }

    public void addGender(Gender gender) {
        if (gender != Gender.UNKNOWN) {
            genders.add(gender);
        }
    }

    public void addLink(Relation relation, FamilyLink link) {
        links.computeIfAbsent(relation, ignored -> new LinkedHashSet<>()).add(link);
    }

    public Set<FamilyLink> links(Relation relation) {
        return Collections.unmodifiableSet(links.getOrDefault(relation, Set.of()));
    }

    public void addCount(Relation relation, int count) {
        counts.computeIfAbsent(relation, ignored -> new LinkedHashSet<>()).add(count);
    }

    public Set<Integer> counts(Relation relation) {
        return Collections.unmodifiableSet(counts.getOrDefault(relation, Set.of()));
    }

    public void markWithoutSpouse() {
        explicitlyWithoutSpouse = true;
    }

    private static void addText(Set<String> values, String value) {
        String normalized = Reference.normalize(value);
        if (normalized != null) {
            values.add(normalized);
        }
    }
}
