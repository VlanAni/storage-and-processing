package nsu.hoi.xml.application.domain;

import java.util.Objects;

public record FamilyLink(Reference reference, Gender gender) {
    public FamilyLink {
        Objects.requireNonNull(reference);
        Objects.requireNonNull(gender);
    }
}
