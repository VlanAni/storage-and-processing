package nsu.hoi.xml.application.services;

import nsu.hoi.xml.application.domain.FamilyLink;
import nsu.hoi.xml.application.domain.Person;
import nsu.hoi.xml.application.domain.Reference;
import nsu.hoi.xml.application.domain.Relation;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Locale;

public final class NewDocumentService {
    public Document build(List<Person> people) throws ParserConfigurationException {
        Document document = DocumentBuilderFactory.newDefaultInstance().newDocumentBuilder().newDocument();
        Element root = document.createElement("people");
        root.setAttribute("count", Integer.toString(people.size()));
        document.appendChild(root);

        for (Person person : people) {
            Element item = document.createElement("person");
            root.appendChild(item);
            if (person.id() != null) {
                item.setAttribute("id", person.id());
            }
            if (person.firstName() != null || person.lastName() != null) {
                Element name = document.createElement("fullname");
                item.appendChild(name);
                appendText(name, "first", person.firstName());
                appendText(name, "family", person.lastName());
            }
            appendText(item, "gender", person.gender().name().toLowerCase(Locale.ROOT));
            appendLinks(item, "parents", Relation.PARENT, person.parents());
            appendLinks(item, "children", Relation.CHILD, person.children());
            appendLinks(item, "siblings", Relation.SIBLING, person.siblings());
            for (FamilyLink spouse : person.spouses()) {
                appendLink(item, Relation.SPOUSE, spouse);
            }
            if (person.explicitlyWithoutSpouse() && person.spouses().isEmpty()) {
                Element noSpouse = document.createElement("spouse");
                noSpouse.setAttribute("status", "none");
                item.appendChild(noSpouse);
            }
        }
        return document;
    }

    public void write(Document document, Path output) throws IOException, TransformerException {
        Path destination = output.toAbsolutePath();
        Path temporary = Files.createTempFile(destination.getParent(), ".people-", ".xml");
        try {
            TransformerFactory factory = TransformerFactory.newDefaultInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            Transformer transformer = factory.newTransformer();
            transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
            transformer.setOutputProperty(OutputKeys.INDENT, "yes");
            try (OutputStream stream = Files.newOutputStream(temporary)) {
                transformer.transform(new DOMSource(document), new StreamResult(stream));
            }
            try {
                Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private void appendText(Element parent, String tag, String value) {
        if (value != null) {
            Element element = parent.getOwnerDocument().createElement(tag);
            element.setTextContent(value);
            parent.appendChild(element);
        }
    }

    private void appendLinks(Element parent, String group, Relation relation, List<FamilyLink> links) {
        if (!links.isEmpty()) {
            Element container = parent.getOwnerDocument().createElement(group);
            parent.appendChild(container);
            for (FamilyLink link : links) {
                appendLink(container, relation, link);
            }
        }
    }

    private void appendLink(Element parent, Relation relation, FamilyLink link) {
        Element element = parent.getOwnerDocument().createElement(relation.xmlTag(link.gender()));
        element.setAttribute(link.reference().kind() == Reference.Kind.ID ? "ref" : "name", link.reference().value());
        parent.appendChild(element);
    }
}
