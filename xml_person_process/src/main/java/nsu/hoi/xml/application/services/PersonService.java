package nsu.hoi.xml.application.services;

import nsu.hoi.xml.application.domain.FamilyLink;
import nsu.hoi.xml.application.domain.Gender;
import nsu.hoi.xml.application.domain.Person;
import nsu.hoi.xml.application.domain.Reference;
import nsu.hoi.xml.application.domain.Relation;
import nsu.hoi.xml.application.parsing.UncleanPerson;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

public final class PersonService {
    public Map<UncleanPerson, Person> build(TemporaryService.Index index, Consumer<ValidationIssue> issues) {
        Map<UncleanPerson, Node> nodes = new LinkedHashMap<>();
        for (UncleanPerson person : index.people()) {
            nodes.put(person, new Node(person));
        }
        List<PendingLink> ambiguous = new ArrayList<>();
        for (Node owner : nodes.values()) {
            for (Relation relation : Relation.values()) {
                for (FamilyLink link : owner.source.links(relation)) {
                    List<UncleanPerson> candidates = index.candidates(link.reference());
                    if (candidates.size() > 1) {
                        ambiguous.add(new PendingLink(owner, relation, link, candidates.stream().map(nodes::get).toList()));
                    } else {
                        Node target = candidates.isEmpty() ? null : nodes.get(candidates.get(0));
                        connect(owner, relation, link, target, "Unresolved", issues);
                    }
                }
            }
        }
        Map<PendingLink, Node> decisions = new LinkedHashMap<>();
        for (PendingLink pending : ambiguous) {
            decisions.put(pending, resolve(pending));
        }
        decisions.forEach((pending, target) ->
                connect(pending.owner(), pending.relation(), pending.link(), target, "Ambiguous", issues));

        for (Node node : nodes.values()) {
            node.gender = genderOf(node, issues);
        }
        Map<UncleanPerson, Person> people = new LinkedHashMap<>();
        nodes.forEach((source, node) -> people.put(source, buildPerson(node, issues)));
        return Collections.unmodifiableMap(people);
    }

    private Node resolve(PendingLink pending) {
        List<Node> compatible = pending.candidates().stream()
                .filter(candidate -> candidate != pending.owner())
                .filter(candidate -> candidate.allowsGender(pending.link().gender()))
                .toList();
        if (compatible.size() == 1) {
            return compatible.get(0);
        }
        List<Node> corroborated = compatible.stream()
                .filter(candidate -> pending.owner().isLinkedTo(pending.relation(), candidate))
                .toList();
        return corroborated.size() == 1 ? corroborated.get(0) : null;
    }

    private void connect(
            Node owner, Relation relation, FamilyLink link, Node target, String missingTarget,
            Consumer<ValidationIssue> issues
    ) {
        if (owner == target) {
            issues.accept(new ValidationIssue(owner.source.label(), "Self-reference as " + relation));
            return;
        }
        boolean added = owner.add(relation, link, target);
        if (target == null) {
            if (added) {
                issues.accept(new ValidationIssue(owner.source.label(), missingTarget
                        + " " + relation + " reference: " + link.reference().value()));
            }
        } else {
            target.add(relation.inverse(), new FamilyLink(owner.reference, Gender.UNKNOWN), owner);
            if (link.gender() != Gender.UNKNOWN) {
                target.genderHints.add(link.gender());
            }
        }
    }

    private Gender genderOf(Node node, Consumer<ValidationIssue> issues) {
        Set<Gender> declared = node.source.genders();
        if (declared.size() > 1) {
            issues.accept(new ValidationIssue(node.source.label(), "Conflicting stated genders: " + declared));
            return Gender.UNKNOWN;
        }
        if (!declared.isEmpty()) {
            return declared.iterator().next();
        }
        if (node.genderHints.size() > 1) {
            issues.accept(new ValidationIssue(node.source.label(), "Conflicting gender hints from family relations"));
            return Gender.UNKNOWN;
        }
        return node.genderHints.isEmpty() ? Gender.UNKNOWN : node.genderHints.iterator().next();
    }

    private Person buildPerson(Node node, Consumer<ValidationIssue> issues) {
        UncleanPerson.Name name = node.source.name();
        return new Person(node.source.id(), name.first(), name.last(), node.gender,
                parentRoles(node, issues), links(node, Relation.CHILD, issues), links(node, Relation.SIBLING, issues),
                links(node, Relation.SPOUSE, issues), node.source.explicitlyWithoutSpouse());
    }

    private List<FamilyLink> parentRoles(Node node, Consumer<ValidationIssue> issues) {
        List<FamilyLink> parents = links(node, Relation.PARENT, issues);
        EnumMap<Gender, Integer> counts = new EnumMap<>(Gender.class);
        for (FamilyLink link : parents) {
            counts.merge(link.gender(), 1, Integer::sum);
        }
        for (Gender gender : List.of(Gender.MALE, Gender.FEMALE)) {
            if (counts.getOrDefault(gender, 0) > 1) {
                issues.accept(new ValidationIssue(node.source.label(), "Multiple candidates for "
                        + Relation.PARENT.xmlTag(gender)));
            }
        }
        return parents.stream()
                .map(link -> link.gender() == Gender.UNKNOWN || counts.get(link.gender()) == 1
                        ? link : new FamilyLink(link.reference(), Gender.UNKNOWN))
                .toList();
    }

    private List<FamilyLink> links(Node node, Relation relation, Consumer<ValidationIssue> issues) {
        Map<String, CandidateLink> candidates = node.links.get(relation);
        if (candidates == null) {
            return List.of();
        }
        List<FamilyLink> result = new ArrayList<>(candidates.size());
        for (CandidateLink candidate : candidates.values()) {
            Gender known = candidate.target == null ? Gender.UNKNOWN : candidate.target.gender;
            Gender role = known;
            if (candidate.hints.size() == 1) {
                role = candidate.hints.iterator().next();
                if (known != Gender.UNKNOWN && role != known) {
                    issues.accept(new ValidationIssue(node.source.label(), "Stated "
                            + relation.xmlTag(role) + " contradicts the gender of " + candidate.reference.value()));
                }
            } else if (candidate.hints.size() > 1) {
                issues.accept(new ValidationIssue(node.source.label(), "Conflicting roles for "
                        + relation + " " + candidate.reference.value()));
            }
            result.add(new FamilyLink(candidate.reference, role));
        }
        return List.copyOf(result);
    }

    private record PendingLink(Node owner, Relation relation, FamilyLink link, List<Node> candidates) {}

    private static final class Node {
        private final UncleanPerson source;
        private final Reference reference;
        private final Set<Gender> genderHints = EnumSet.noneOf(Gender.class);
        private final EnumMap<Relation, Map<String, CandidateLink>> links = new EnumMap<>(Relation.class);
        private Gender gender;

        Node(UncleanPerson source) {
            this.source = source;
            reference = source.id() == null
                    ? new Reference(Reference.Kind.NAME, source.name().fullName())
                    : new Reference(Reference.Kind.ID, source.id());
        }

        boolean allowsGender(Gender gender) {
            Set<Gender> declared = source.genders();
            Set<Gender> known = declared.isEmpty() ? genderHints : declared;
            return gender == Gender.UNKNOWN || known.size() != 1 || known.contains(gender);
        }

        boolean isLinkedTo(Relation relation, Node target) {
            CandidateLink link = links.getOrDefault(relation, Map.of()).get(target.reference.key());
            return link != null && link.target == target;
        }

        boolean add(Relation relation, FamilyLink link, Node target) {
            Reference canonical = target == null ? link.reference() : target.reference;
            Map<String, CandidateLink> related = links.computeIfAbsent(relation, ignored -> new LinkedHashMap<>());
            String key = canonical.key();
            boolean added = !related.containsKey(key);
            CandidateLink candidate = related.computeIfAbsent(key, ignored -> new CandidateLink(canonical, target));
            if (link.gender() != Gender.UNKNOWN) {
                candidate.hints.add(link.gender());
            }
            return added;
        }
    }

    private static final class CandidateLink {
        private final Reference reference;
        private final Node target;
        private final Set<Gender> hints = EnumSet.noneOf(Gender.class);

        CandidateLink(Reference reference, Node target) {
            this.reference = reference;
            this.target = target;
        }
    }
}
