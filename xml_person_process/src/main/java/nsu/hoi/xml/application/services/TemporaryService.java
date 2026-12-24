package nsu.hoi.xml.application.services;

import nsu.hoi.xml.application.domain.FamilyLink;
import nsu.hoi.xml.application.domain.Reference;
import nsu.hoi.xml.application.domain.Relation;
import nsu.hoi.xml.application.parsing.TemporaryRecord;
import nsu.hoi.xml.application.parsing.UncleanPerson;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

public final class TemporaryService {
    private final Map<String, UncleanPerson> peopleById = new LinkedHashMap<>();
    private final Map<String, List<NameFragment>> fragmentsByName = new LinkedHashMap<>();
    private final Consumer<ValidationIssue> issues;

    public TemporaryService(Consumer<ValidationIssue> issues) {
        this.issues = issues;
    }

    public void add(TemporaryRecord record) {
        String label = "line " + record.line();
        if (record.ids().size() == 1) {
            String id = record.ids().iterator().next();
            peopleById.computeIfAbsent(id, UncleanPerson::new).merge(record);
            return;
        }
        if (record.ids().size() > 1) {
            issues.accept(new ValidationIssue(label, "Conflicting IDs in one record: " + record.ids()));
        }
        UncleanPerson partial = new UncleanPerson(null);
        partial.merge(record);
        String fullName = partial.name().fullName();
        if (fullName == null) {
            issues.accept(new ValidationIssue(label, "Skipped a record without a unique ID or a full name"));
            return;
        }
        fragmentsByName.computeIfAbsent(Reference.nameKey(fullName), ignored -> new ArrayList<>())
                .add(new NameFragment(record.line(), partial));
    }

    public Index merge() {
        Map<String, UncleanPerson> mergedById = new LinkedHashMap<>();
        peopleById.forEach((id, person) -> mergedById.put(id, person.copy()));
        Map<String, Set<UncleanPerson>> identifiedByName = indexNames(mergedById.values());
        List<UncleanPerson> people = new ArrayList<>(mergedById.values());
        Map<NameFragment, Set<UncleanPerson>> ambiguous = new LinkedHashMap<>();
        for (List<NameFragment> fragments : fragmentsByName.values()) {
            Set<UncleanPerson> candidates = new LinkedHashSet<>();
            for (NameFragment fragment : fragments) {
                candidates.addAll(candidatesFor(fragment, identifiedByName));
            }
            if (candidates.size() <= 1) {
                UncleanPerson person = candidates.stream().findFirst().orElseGet(() -> {
                    UncleanPerson unnamedById = new UncleanPerson(null);
                    people.add(unnamedById);
                    return unnamedById;
                });
                for (NameFragment fragment : fragments) {
                    person.mergeNameOnly(fragment.person());
                }
            } else {
                for (NameFragment fragment : fragments) {
                    Set<UncleanPerson> matches = candidatesFor(fragment, identifiedByName);
                    ambiguous.put(fragment, matches.isEmpty() ? candidates : matches);
                }
            }
        }
        if (!ambiguous.isEmpty()) {
            resolveFragments(ambiguous, new Index(people, mergedById));
        }
        return new Index(people, mergedById);
    }

    private static Set<UncleanPerson> candidatesFor(
            NameFragment fragment, Map<String, Set<UncleanPerson>> identifiedByName
    ) {
        Set<UncleanPerson> candidates = new LinkedHashSet<>();
        for (String alias : fragment.person().nameAliases()) {
            candidates.addAll(identifiedByName.getOrDefault(Reference.nameKey(alias), Set.of()));
        }
        return candidates;
    }

    private void resolveFragments(Map<NameFragment, Set<UncleanPerson>> ambiguous, Index index) {
        Map<NameFragment, UncleanPerson> assignments = new LinkedHashMap<>();
        for (Map.Entry<NameFragment, Set<UncleanPerson>> entry : ambiguous.entrySet()) {
            NameFragment fragment = entry.getKey();
            Set<UncleanPerson> candidates = entry.getValue();
            UncleanPerson target = resolveFragment(fragment.person(), candidates, index);
            if (target == null) {
                issues.accept(new ValidationIssue(fragment.person().label() + " (line " + fragment.line() + ")",
                        "Ambiguous name-only record matches IDs "
                                + candidates.stream().map(UncleanPerson::id).toList()
                                + "; fragment left unassigned; " + fragment.describe()));
            } else {
                assignments.put(fragment, target);
            }
        }
        assignments.forEach((fragment, target) -> target.mergeNameOnly(fragment.person()));
    }

    private static UncleanPerson resolveFragment(UncleanPerson fragment, Set<UncleanPerson> candidates, Index index) {
        List<UncleanPerson> compatible = candidates.stream()
                .filter(candidate -> !disagree(fragment.genders(), candidate.genders()))
                .filter(candidate -> !disagree(fragment.counts(Relation.CHILD), candidate.counts(Relation.CHILD)))
                .filter(candidate -> !disagree(fragment.counts(Relation.SIBLING), candidate.counts(Relation.SIBLING)))
                .toList();
        if (compatible.size() == 1) {
            return compatible.get(0);
        }
        List<UncleanPerson> familyMatches = compatible.stream()
                .filter(candidate -> sharesFamilyLink(fragment, candidate, index))
                .toList();
        return familyMatches.size() == 1 ? familyMatches.get(0) : null;
    }

    private static boolean disagree(Set<?> first, Set<?> second) {
        return first.size() == 1 && second.size() == 1 && !first.equals(second);
    }

    private static boolean sharesFamilyLink(UncleanPerson fragment, UncleanPerson candidate, Index index) {
        for (Relation relation : Relation.values()) {
            for (FamilyLink link : fragment.links(relation)) {
                List<UncleanPerson> relatives = index.candidates(link.reference());
                if (relatives.size() != 1 || relatives.get(0) == candidate) {
                    continue;
                }
                UncleanPerson relative = relatives.get(0);
                if (hasLinkTo(candidate, relation, relative, index)
                        || hasLinkTo(relative, relation.inverse(), candidate, index)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean hasLinkTo(UncleanPerson origin, Relation relation, UncleanPerson target, Index index) {
        return origin.links(relation).stream().anyMatch(link -> {
            List<UncleanPerson> matches = index.candidates(link.reference());
            return matches.size() == 1 && matches.get(0) == target;
        });
    }

    private record NameFragment(int line, UncleanPerson person) {
        String describe() {
            List<String> values = new ArrayList<>();
            values.add("names=" + person.nameAliases());
            values.add("gender=" + person.genders());
            if (person.explicitlyWithoutSpouse()) {
                values.add("spouse=NONE");
            }
            for (Relation relation : Relation.values()) {
                if (!person.links(relation).isEmpty()) {
                    values.add(relation + "=" + person.links(relation));
                }
                if (!person.counts(relation).isEmpty()) {
                    values.add(relation + " counts=" + person.counts(relation));
                }
            }
            return String.join(", ", values);
        }
    }

    private static Map<String, Set<UncleanPerson>> indexNames(Iterable<UncleanPerson> people) {
        Map<String, Set<UncleanPerson>> index = new LinkedHashMap<>();
        for (UncleanPerson person : people) {
            for (String alias : person.nameAliases()) {
                index.computeIfAbsent(Reference.nameKey(alias), ignored -> new LinkedHashSet<>()).add(person);
            }
        }
        return index;
    }

    public static final class Index {
        private final List<UncleanPerson> people;
        private final Map<String, UncleanPerson> byId;
        private final Map<String, Set<UncleanPerson>> byName;

        private Index(List<UncleanPerson> people, Map<String, UncleanPerson> byId) {
            this.people = List.copyOf(people);
            this.byId = Map.copyOf(byId);
            this.byName = indexNames(people);
        }

        public List<UncleanPerson> people() {
            return people;
        }

        public List<UncleanPerson> candidates(Reference ref) {
            if (ref.kind() == Reference.Kind.ID) {
                UncleanPerson match = byId.get(ref.value());
                return match == null ? List.of() : List.of(match);
            }
            return List.copyOf(byName.getOrDefault(Reference.nameKey(ref.value()), Set.of()));
        }
    }
}
