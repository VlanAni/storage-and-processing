package nsu.hoi.xml.application.services;

import nsu.hoi.xml.application.domain.FamilyLink;
import nsu.hoi.xml.application.domain.Gender;
import nsu.hoi.xml.application.domain.Reference;
import nsu.hoi.xml.application.domain.Relation;
import nsu.hoi.xml.application.parsing.TemporaryRecord;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Pattern;

public final class ParsingService {
    private static final Pattern ID_LIST = Pattern.compile("P[0-9]+(?: P[0-9]+)*");

    public record Summary(Integer declaredPeople, int recordsRead) {}

    public Summary parse(Path source, Consumer<TemporaryRecord> records, Consumer<ValidationIssue> issues)
            throws IOException, XMLStreamException {
        XMLInputFactory factory = XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        try (InputStream input = new BufferedInputStream(Files.newInputStream(source))) {
            XMLStreamReader reader = factory.createXMLStreamReader(input);
            try {
                return readDocument(reader, records, issues);
            } finally {
                reader.close();
            }
        }
    }

    private Summary readDocument(
            XMLStreamReader reader, Consumer<TemporaryRecord> records, Consumer<ValidationIssue> issues
    ) throws XMLStreamException {
        int event;
        do {
            event = next(reader);
        } while (event != XMLStreamConstants.START_ELEMENT && reader.hasNext());
        if (event != XMLStreamConstants.START_ELEMENT || !reader.getLocalName().equals("people")) {
            throw new XMLStreamException("Expected the <people> root", reader.getLocation());
        }
        Integer count = readCount(attribute(reader, "count"), "<people count>", "document", issues);
        int recordsRead = 0;
        while (true) {
            event = next(reader);
            if (event == XMLStreamConstants.END_ELEMENT) {
                break;
            }
            if (event == XMLStreamConstants.START_ELEMENT) {
                int line = reader.getLocation().getLineNumber();
                Tag tag = readTag(reader, 1);
                if (tag.name().equals("person")) {
                    records.accept(toRecord(tag, line, issues));
                    recordsRead++;
                } else {
                    issues.accept(new ValidationIssue("line " + line, "Unexpected <" + tag.name() + "> under <people>"));
                }
            } else if (event == XMLStreamConstants.CHARACTERS && !reader.isWhiteSpace()) {
                throw new XMLStreamException("Expected a <person> element", reader.getLocation());
            }
        }
        while (reader.hasNext()) {
            next(reader);
        }
        return new Summary(count, recordsRead);
    }

    private Tag readTag(XMLStreamReader reader, int depth) throws XMLStreamException {
        if (depth > 64) {
            throw new XMLStreamException("XML elements are nested too deeply", reader.getLocation());
        }
        String name = reader.getLocalName();
        Map<String, String> attributes = new LinkedHashMap<>();
        for (int i = 0; i < reader.getAttributeCount(); i++) {
            attributes.put(reader.getAttributeLocalName(i), reader.getAttributeValue(i));
        }
        StringBuilder text = new StringBuilder();
        List<Tag> children = new ArrayList<>();
        while (true) {
            int event = next(reader);
            switch (event) {
                case XMLStreamConstants.END_ELEMENT -> {
                    return new Tag(name, attributes, Reference.normalize(text.toString()), children);
                }
                case XMLStreamConstants.START_ELEMENT -> children.add(readTag(reader, depth + 1));
                case XMLStreamConstants.CHARACTERS, XMLStreamConstants.CDATA, XMLStreamConstants.SPACE ->
                        text.append(reader.getText());
                default -> { }
            }
        }
    }

    private int next(XMLStreamReader reader) throws XMLStreamException {
        if (!reader.hasNext()) {
            throw new XMLStreamException("Unexpected end of XML", reader.getLocation());
        }
        int event = reader.next();
        if (event == XMLStreamConstants.DTD || event == XMLStreamConstants.ENTITY_REFERENCE) {
            throw new XMLStreamException("DTD and declared entities are not supported", reader.getLocation());
        }
        return event;
    }

    private TemporaryRecord toRecord(Tag person, int line, Consumer<ValidationIssue> issues) {
        TemporaryRecord record = new TemporaryRecord(line);
        String subject = "line " + line;
        record.addId(person.attributes().get("id"));
        record.addFullName(person.attributes().get("name"));
        for (Tag tag : person.children()) {
            switch (tag.name()) {
                case "id" -> tag.values().forEach(record::addId);
                case "firstname", "first-name", "first" -> tag.values().forEach(record::addFirstName);
                case "surname", "family-name", "lastname", "last-name", "family" ->
                        tag.values().forEach(record::addLastName);
                case "fullname", "full-name" -> readFullName(record, tag, subject, issues);
                case "gender" -> tag.values().forEach(value -> readGender(record, value, subject, issues));
                case "children-number", "siblings-number" -> {
                    Relation relation = tag.name().equals("children-number") ? Relation.CHILD : Relation.SIBLING;
                    if (tag.values().isEmpty()) {
                        issues.accept(new ValidationIssue(subject, "Missing value for <" + tag.name() + ">"));
                    }
                    for (String value : tag.values()) {
                        Integer count = readCount(value, tag.name(), subject, issues);
                        if (count != null) {
                            record.addCount(relation, count);
                        }
                    }
                }
                default -> {
                    if (!readRelationship(record, tag, subject, issues)) {
                        issues.accept(new ValidationIssue(subject, "Unrecognized person field <" + tag.name() + ">"));
                    }
                }
            }
        }
        return record;
    }

    private void readFullName(TemporaryRecord record, Tag tag, String subject, Consumer<ValidationIssue> issues) {
        tag.values().forEach(record::addFullName);
        List<String> first = new ArrayList<>();
        List<String> last = new ArrayList<>();
        for (Tag part : tag.children()) {
            switch (part.name()) {
                case "firstname", "first-name", "first" -> first.addAll(part.values());
                case "surname", "family-name", "lastname", "last-name", "family", "last" -> last.addAll(part.values());
                default -> issues.accept(new ValidationIssue(subject, "Unrecognized name field <" + part.name() + ">"));
            }
        }
        first.forEach(record::addFirstName);
        last.forEach(record::addLastName);
        if (first.size() == 1 && last.size() == 1) {
            record.addFullName(first.get(0) + " " + last.get(0));
        }
    }

    private void readGender(TemporaryRecord record, String value, String subject, Consumer<ValidationIssue> issues) {
        switch (value.toLowerCase(Locale.ROOT)) {
            case "m", "male" -> record.addGender(Gender.MALE);
            case "f", "female" -> record.addGender(Gender.FEMALE);
            case "unknown" -> { }
            default -> issues.accept(new ValidationIssue(subject, "Invalid gender: " + value));
        }
    }

    private boolean readRelationship(
            TemporaryRecord record, Tag tag, String subject, Consumer<ValidationIssue> issues
    ) {
        Relation relation = switch (tag.name()) {
            case "parent", "parents", "mother", "father" -> Relation.PARENT;
            case "child", "children", "son", "daughter" -> Relation.CHILD;
            case "sibling", "siblings", "brother", "sister" -> Relation.SIBLING;
            case "spouse", "spouce", "husband", "wife" -> Relation.SPOUSE;
            default -> null;
        };
        if (relation == null) {
            return false;
        }
        Gender gender = switch (tag.name()) {
            case "father", "son", "brother", "husband" -> Gender.MALE;
            case "mother", "daughter", "sister", "wife" -> Gender.FEMALE;
            default -> Gender.UNKNOWN;
        };
        addLinks(record, tag, relation, gender);
        for (Tag child : tag.children()) {
            if (!readRelationship(record, child, subject, issues)) {
                issues.accept(new ValidationIssue(subject, "Unrecognized relation field <" + child.name() + ">"));
            }
        }
        return true;
    }

    private void addLinks(TemporaryRecord record, Tag tag, Relation relation, Gender gender) {
        for (Map.Entry<String, String> attribute : tag.attributes().entrySet()) {
            switch (attribute.getKey()) {
                case "id", "ref" -> addLinkValue(record, relation, gender, attribute.getValue(), Reference.Kind.ID);
                case "name" -> addLinkValue(record, relation, gender, attribute.getValue(), Reference.Kind.NAME);
                case "value", "val" -> addLinkValue(record, relation, gender, attribute.getValue(), null);
                case "status" -> {
                    if (relation == Relation.SPOUSE && attribute.getValue().equalsIgnoreCase("none")) {
                        record.markWithoutSpouse();
                    }
                }
                default -> { }
            }
        }
        addLinkValue(record, relation, gender, tag.text(), null);
    }

    private void addLinkValue(
            TemporaryRecord record, Relation relation, Gender gender, String rawValue, Reference.Kind explicitKind
    ) {
        String value = Reference.normalize(rawValue);
        if (value == null || value.equalsIgnoreCase("unknown")) {
            return;
        }
        if (value.equalsIgnoreCase("none")) {
            if (relation == Relation.SPOUSE) {
                record.markWithoutSpouse();
            }
            return;
        }
        if (explicitKind == Reference.Kind.ID || (explicitKind == null && ID_LIST.matcher(value).matches())) {
            for (String id : value.split(" ")) {
                record.addLink(relation, new FamilyLink(new Reference(Reference.Kind.ID, id), gender));
            }
            return;
        }
        record.addLink(relation, new FamilyLink(new Reference(Reference.Kind.NAME, value), gender));
    }

    private Integer readCount(String value, String field, String subject, Consumer<ValidationIssue> issues) {
        if (value == null) {
            return null;
        }
        try {
            int count = Integer.parseInt(value);
            if (count >= 0) {
                return count;
            }
        } catch (NumberFormatException ignored) {
        }
        issues.accept(new ValidationIssue(subject, "Invalid count for " + field + ": " + value));
        return null;
    }

    private static String attribute(XMLStreamReader reader, String name) {
        return Reference.normalize(reader.getAttributeValue(null, name));
    }

    private record Tag(String name, Map<String, String> attributes, String text, List<Tag> children) {
        List<String> values() {
            List<String> result = new ArrayList<>();
            for (String key : List.of("value", "val")) {
                String value = Reference.normalize(attributes.get(key));
                if (value != null) {
                    result.add(value);
                }
            }
            if (text != null) {
                result.add(text);
            }
            return result;
        }
    }
}
