package nsu.hoi.xml.application.domain;

public enum Relation {
    PARENT, CHILD, SIBLING, SPOUSE;

    public Relation inverse() {
        return switch (this) {
            case PARENT -> CHILD;
            case CHILD -> PARENT;
            case SIBLING, SPOUSE -> this;
        };
    }

    public String xmlTag(Gender gender) {
        return switch (this) {
            case PARENT -> switch (gender) {
                case MALE -> "father";
                case FEMALE -> "mother";
                case UNKNOWN -> "parent";
            };
            case CHILD -> switch (gender) {
                case MALE -> "son";
                case FEMALE -> "daughter";
                case UNKNOWN -> "child";
            };
            case SIBLING -> switch (gender) {
                case MALE -> "brother";
                case FEMALE -> "sister";
                case UNKNOWN -> "sibling";
            };
            case SPOUSE -> switch (gender) {
                case MALE -> "husband";
                case FEMALE -> "wife";
                case UNKNOWN -> "spouse";
            };
        };
    }
}
