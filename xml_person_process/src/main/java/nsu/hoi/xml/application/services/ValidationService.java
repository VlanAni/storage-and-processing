package nsu.hoi.xml.application.services;

import nsu.hoi.xml.application.domain.Person;
import nsu.hoi.xml.application.domain.Reference;
import nsu.hoi.xml.application.domain.Relation;
import nsu.hoi.xml.application.parsing.UncleanPerson;

import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

public final class ValidationService {
    public void validate(
            Integer declaredPeople, Map<UncleanPerson, Person> people,
            Consumer<ValidationIssue> issues
    ) {
        if (declaredPeople != null && declaredPeople != people.size()) {
            issues.accept(new ValidationIssue("document", "Declared people: "
                    + declaredPeople + "; collected: " + people.size()));
        }
        for (Map.Entry<UncleanPerson, Person> entry : people.entrySet()) {
            UncleanPerson source = entry.getKey();
            Person person = entry.getValue();
            validateNames(source, issues);
            validateCount(source, Relation.CHILD, person.children().size(), issues);
            validateCount(source, Relation.SIBLING, person.siblings().size(), issues);
            if (person.parents().size() > 2) {
                issues.accept(new ValidationIssue(source.label(), "More than two parent candidates"));
            }
            if (person.spouses().size() > 1) {
                issues.accept(new ValidationIssue(source.label(), "Multiple spouse candidates"));
            }
            if (person.explicitlyWithoutSpouse() && !person.spouses().isEmpty()) {
                issues.accept(new ValidationIssue(source.label(), "Spouse is both stated and marked NONE"));
            }
        }
    }

    private void validateNames(UncleanPerson source, Consumer<ValidationIssue> issues) {
        checkNameVariants(source, "first names", source.firstNames(), issues);
        checkNameVariants(source, "last names", source.lastNames(), issues);
        checkNameVariants(source, "full names", source.nameAliases(), issues);
    }

    private void checkNameVariants(
            UncleanPerson source, String field, Set<String> names, Consumer<ValidationIssue> issues
    ) {
        if (names.stream().map(Reference::nameKey).distinct().count() > 1) {
            issues.accept(new ValidationIssue(source.label(), "Conflicting " + field + ": " + names));
        }
    }

    private void validateCount(
            UncleanPerson source, Relation relation, int actual, Consumer<ValidationIssue> issues
    ) {
        Set<Integer> declared = source.counts(relation);
        if (declared.size() > 1) {
            issues.accept(new ValidationIssue(source.label(),
                    "Conflicting declared " + relation + " counts: " + declared));
        }
        for (int expected : declared) {
            if (expected != actual) {
                issues.accept(new ValidationIssue(source.label(),
                        "Declared " + relation + " count " + expected + "; collected " + actual));
            }
        }
    }

}
