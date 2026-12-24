package nsu.hoi.xml.application;

import nsu.hoi.xml.application.domain.Person;
import nsu.hoi.xml.application.parsing.UncleanPerson;
import nsu.hoi.xml.application.services.NewDocumentService;
import nsu.hoi.xml.application.services.ParsingService;
import nsu.hoi.xml.application.services.PersonService;
import nsu.hoi.xml.application.services.TemporaryService;
import nsu.hoi.xml.application.services.ValidationIssue;
import nsu.hoi.xml.application.services.ValidationService;

import javax.xml.parsers.ParserConfigurationException;
import javax.xml.stream.XMLStreamException;
import javax.xml.transform.TransformerException;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public final class Main {
    private Main() {}

    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    static int run(String[] args, PrintStream out, PrintStream err) {
        if (args.length == 1 && args[0].equals("--help")) {
            usage(out);
            return 0;
        }
        if (args.length != 2) {
            usage(err);
            return 1;
        }
        try {
            Path input = Path.of(args[0]).toAbsolutePath().normalize();
            Path output = Path.of(args[1]).toAbsolutePath().normalize();
            if (input.equals(output) || (Files.exists(output) && Files.isSameFile(input, output))) {
                err.println("Input and output must be different files.");
                return 1;
            }
            Diagnostics diagnostics = new Diagnostics(err);
            TemporaryService temporary = new TemporaryService(diagnostics);
            ParsingService.Summary summary = new ParsingService().parse(input, temporary::add, diagnostics);
            TemporaryService.Index index = temporary.merge();
            Map<UncleanPerson, Person> people = new PersonService().build(index, diagnostics);
            new ValidationService().validate(summary.declaredPeople(), people, diagnostics);

            NewDocumentService documents = new NewDocumentService();
            documents.write(documents.build(List.copyOf(people.values())), output);
            out.printf("Processed %d XML records, wrote %d people to %s. Consistency issues: %d.%n",
                    summary.recordsRead(), people.size(), output, diagnostics.count);
            return diagnostics.count == 0 ? 0 : 2;
        } catch (IOException | XMLStreamException | ParserConfigurationException |
                 TransformerException | InvalidPathException exception) {
            err.println("Cannot complete conversion: " + exception.getMessage());
            return 1;
        }
    }

    private static void usage(PrintStream stream) {
        stream.println("Usage: java -jar hoi-xml-1.0.0.jar /full/path/persons.xml /full/path/normalized.xml");
    }

    private static final class Diagnostics implements Consumer<ValidationIssue> {
        private final PrintStream stream;
        private int count;

        Diagnostics(PrintStream stream) {
            this.stream = stream;
        }

        @Override
        public void accept(ValidationIssue issue) {
            count++;
            stream.println(issue);
        }
    }
}
