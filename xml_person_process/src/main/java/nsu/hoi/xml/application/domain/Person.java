package nsu.hoi.xml.application.domain;

import java.util.List;
import java.util.Objects;

public record Person(
        String id, String firstName, String lastName, Gender gender,
        List<FamilyLink> parents, List<FamilyLink> children,
        List<FamilyLink> siblings, List<FamilyLink> spouses, boolean explicitlyWithoutSpouse
) {
    public Person {
        id = Reference.normalize(id);
        firstName = Reference.normalize(firstName);
        lastName = Reference.normalize(lastName);
        if (id == null && (firstName == null || lastName == null)) {
            throw new IllegalArgumentException("An ID or full name is required");
        }
        Objects.requireNonNull(gender);
        parents = List.copyOf(parents);
        children = List.copyOf(children);
        siblings = List.copyOf(siblings);
        spouses = List.copyOf(spouses);
    }

    public String fullName() {
        return firstName == null || lastName == null ? null : firstName + " " + lastName;
    }
}
