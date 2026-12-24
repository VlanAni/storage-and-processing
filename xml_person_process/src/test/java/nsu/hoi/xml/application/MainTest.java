package nsu.hoi.xml.application;

import nsu.hoi.xml.application.domain.FamilyLink;
import nsu.hoi.xml.application.domain.Gender;
import nsu.hoi.xml.application.domain.Person;
import nsu.hoi.xml.application.domain.Reference;
import nsu.hoi.xml.application.services.NewDocumentService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Element;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MainTest {
    @TempDir Path directory;

    @Test
    void domBuildsStructuredRolesAndPreservesTextAndNameReferences() throws Exception {
        var sister = new FamilyLink(new Reference(Reference.Kind.NAME, "Éva O’Neil & Co"), Gender.FEMALE);
        var brother = new FamilyLink(new Reference(Reference.Kind.ID, "P2"), Gender.MALE);
        var father = new FamilyLink(new Reference(Reference.Kind.ID, "P3"), Gender.MALE);
        Person person = new Person(null, "Jo", "A & B", Gender.UNKNOWN,
                List.of(father), List.of(), List.of(sister, brother), List.of(), true);
        NewDocumentService service = new NewDocumentService();
        Path output = directory.resolve("normalized.xml");
        service.write(service.build(List.of(person)), output);
        Element people = DocumentBuilderFactory.newDefaultInstance().newDocumentBuilder()
                .parse(output.toFile()).getDocumentElement();

        assertEquals("1", people.getAttribute("count"));
        assertFalse(element(people, "person").hasAttribute("id"));
        assertEquals("A & B", element(people, "family").getTextContent());
        assertEquals("unknown", element(people, "gender").getTextContent());
        assertEquals("P3", element(people, "father").getAttribute("ref"));
        assertEquals("P2", element(people, "brother").getAttribute("ref"));
        assertEquals("Éva O’Neil & Co", element(people, "sister").getAttribute("name"));
        assertEquals("none", element(people, "spouse").getAttribute("status"));
    }

    @Test
    void cliWritesTheDocumentAndCanNormalizeItAgain() throws Exception {
        Path source = Files.writeString(directory.resolve("persons with spaces.xml"), """
                <people count="2">
                    <person name="Ada Doe"><gender>F</gender><spouce value="NONE"/><siblings val="P2"/></person>
                    <person id="P1"><fullname><first>Ada</first><family>Doe</family></fullname></person>
                    <person id="P2" name="John Doe"><gender>M</gender></person>
                </people>
                """);
        Path destination = directory.resolve("normalized with spaces.xml");
        Path repeated = directory.resolve("normalized twice.xml");

        assertEquals(0, invoke(source, destination).exitCode());
        assertEquals(0, invoke(destination, repeated).exitCode());
        assertEquals(Files.readString(destination), Files.readString(repeated));
        Element people = DocumentBuilderFactory.newDefaultInstance().newDocumentBuilder()
                .parse(destination.toFile()).getDocumentElement();
        assertEquals("2", people.getAttribute("count"));
        assertEquals(2, people.getElementsByTagName("person").getLength());
        assertEquals("P2", element(people, "brother").getAttribute("ref"));
        assertEquals("P1", element(people, "sister").getAttribute("ref"));
        assertEquals("none", element(people, "spouse").getAttribute("status"));
    }

    @Test
    void cliReportsConsistencyIssuesAndStillWritesOutput() throws Exception {
        Path source = Files.writeString(directory.resolve("persons.xml"),
                "<people count='2'><person id='P1'><children-number value='1'/></person></people>");
        Path destination = directory.resolve("normalized.xml");

        Outcome outcome = invoke(source, destination);

        assertEquals(2, outcome.exitCode());
        assertTrue(outcome.err().contains("Declared people: 2; collected: 1"));
        assertTrue(outcome.err().contains("Declared CHILD count 1; collected 0"));
        assertTrue(outcome.out().contains("Consistency issues: 2"));
        assertTrue(Files.isRegularFile(destination));
    }

    @Test
    void cliKeepsInputAndExistingOutputOnFatalErrors() throws Exception {
        String malformed = "<people><person id='P1'/>";
        Path source = Files.writeString(directory.resolve("persons.xml"), malformed);
        Path destination = Files.writeString(directory.resolve("normalized.xml"), "previous content");

        assertEquals(1, invoke(source, destination).exitCode());
        assertEquals("previous content", Files.readString(destination));
        assertEquals(1, invoke(source, source).exitCode());
        Path sameInput = Files.createLink(directory.resolve("same-persons.xml"), source);
        assertEquals(1, invoke(source, sameInput).exitCode());
        assertEquals(malformed, Files.readString(source));
        assertEquals(1, invoke(source).exitCode());
    }

    private static Element element(Element scope, String name) {
        return (Element) scope.getElementsByTagName(name).item(0);
    }

    private static Outcome invoke(Path... paths) {
        var out = new ByteArrayOutputStream();
        var err = new ByteArrayOutputStream();
        String[] args = java.util.Arrays.stream(paths).map(Path::toString).toArray(String[]::new);
        int exit = Main.run(args, new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
        return new Outcome(exit, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
    }

    private record Outcome(int exitCode, String out, String err) {}
}
