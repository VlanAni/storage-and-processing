package nsu.hoi.xml.application.services;

public record ValidationIssue(String subject, String message) {
    @Override
    public String toString() {
        return subject + ": " + message;
    }
}
