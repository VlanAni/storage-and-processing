package nsu.hoi.xml.application.parsing;

import nsu.hoi.xml.application.domain.FamilyLink;
import nsu.hoi.xml.application.domain.Gender;
import nsu.hoi.xml.application.domain.Reference;
import nsu.hoi.xml.application.domain.Relation;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Set;

public final class UncleanPerson {
    private final String id;
    private final Set<String> firstNames = new LinkedHashSet<>();
    private final Set<String> lastNames = new LinkedHashSet<>();
    private final Set<String> fullNames = new LinkedHashSet<>();
    private final Set<Gender> genders = EnumSet.noneOf(Gender.class);
    private final EnumMap<Relation, Set<FamilyLink>> links = new EnumMap<>(Relation.class);
    private final EnumMap<Relation, Set<Integer>> counts = new EnumMap<>(Relation.class);
    private boolean explicitlyWithoutSpouse;

    public UncleanPerson(String id) {
        this.id = id;
    }

    public void merge(TemporaryRecord record) {
        if (id != null && !record.ids().isEmpty() && !record.ids().equals(Set.of(id))) {
            throw new IllegalArgumentException("Record IDs do not match " + id);
        }
        firstNames.addAll(record.firstNames());
        lastNames.addAll(record.lastNames());
        fullNames.addAll(record.fullNames());
        genders.addAll(record.genders());
        explicitlyWithoutSpouse |= record.explicitlyWithoutSpouse();
        for (Relation relation : Relation.values()) {
            addAll(links, relation, record.links(relation));
            addAll(counts, relation, record.counts(relation));
        }
    }

    public void mergeNameOnly(UncleanPerson other) {
        if (other.id != null) {
            throw new IllegalArgumentException("Expected an aggregate without an ID");
        }
        append(other);
    }

    public UncleanPerson copy() {
        UncleanPerson copy = new UncleanPerson(id);
        copy.append(this);
        return copy;
    }

    private void append(UncleanPerson other) {
        firstNames.addAll(other.firstNames);
        lastNames.addAll(other.lastNames);
        fullNames.addAll(other.fullNames);
        genders.addAll(other.genders);
        explicitlyWithoutSpouse |= other.explicitlyWithoutSpouse;
        other.links.forEach((relation, values) -> addAll(links, relation, values));
        other.counts.forEach((relation, values) -> addAll(counts, relation, values));
    }

    public String id() { return id; }
    public Set<String> firstNames() { return Collections.unmodifiableSet(firstNames); }
    public Set<String> lastNames() { return Collections.unmodifiableSet(lastNames); }
    public Set<String> fullNames() { return Collections.unmodifiableSet(fullNames); }
    public Set<Gender> genders() { return Collections.unmodifiableSet(genders); }
    public boolean explicitlyWithoutSpouse() { return explicitlyWithoutSpouse; }

    public Set<FamilyLink> links(Relation relation) {
        return Collections.unmodifiableSet(links.getOrDefault(relation, Set.of()));
    }

    public Set<Integer> counts(Relation relation) {
        return Collections.unmodifiableSet(counts.getOrDefault(relation, Set.of()));
    }

    public Name name() {
        String first = firstNames.stream().findFirst().orElse(null);
        String last = lastNames.stream().findFirst().orElse(null);
        String full = fullNames.stream().filter(value -> value.contains(" ")).findFirst().orElse(null);
        if (full != null && (first == null || last == null)) {
            if (first != null && full.regionMatches(true, 0, first + " ", 0, first.length() + 1)) {
                last = full.substring(first.length() + 1);
            } else if (last != null && full.regionMatches(
                    true, full.length() - last.length() - 1, " " + last, 0, last.length() + 1)) {
                first = full.substring(0, full.length() - last.length() - 1);
            } else {
                int space = full.indexOf(' ');
                first = first == null ? full.substring(0, space) : first;
                last = last == null ? full.substring(space + 1) : last;
            }
        } else if (first == null) {
            first = fullNames.stream().findFirst().orElse(null);
        }
        return new Name(first, last);
    }

    public Set<String> nameAliases() {
        Set<String> aliases = new LinkedHashSet<>();
        for (String fullName : fullNames) {
            if (fullName.contains(" ")) {
                aliases.add(fullName);
            }
        }
        String fullName = name().fullName();
        if (fullName != null) {
            aliases.add(fullName);
        }
        return aliases;
    }

    public String label() {
        return id == null ? name().fullName() : id;
    }

    public record Name(String first, String last) {
        public String fullName() {
            return first == null || last == null ? null : first + " " + last;
        }
    }

    private static <T> void addAll(EnumMap<Relation, Set<T>> destination, Relation relation, Set<T> values) {
        if (!values.isEmpty()) {
            destination.computeIfAbsent(relation, ignored -> new LinkedHashSet<>()).addAll(values);
        }
    }
}
