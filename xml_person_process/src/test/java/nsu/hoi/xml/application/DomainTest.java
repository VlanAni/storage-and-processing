package nsu.hoi.xml.application;

import nsu.hoi.xml.application.domain.*;
import nsu.hoi.xml.application.parsing.TemporaryRecord;
import nsu.hoi.xml.application.parsing.UncleanPerson;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class DomainTest {
    @Test
    void personCopiesRelationsAndAllowsPartialRecordsWithId() {
        List<FamilyLink> parents = new ArrayList<>();
        parents.add(new FamilyLink(new Reference(Reference.Kind.ID, "P2"), Gender.MALE));
        Person person = new Person("P1", null, "Doe", Gender.UNKNOWN, parents,
                List.of(), List.of(), List.of(), false);
        parents.clear();

        assertEquals(1, person.parents().size());
        assertNull(person.firstName());
        assertNull(person.fullName());
        assertThrows(UnsupportedOperationException.class, () -> person.parents().clear());
        assertThrows(IllegalArgumentException.class, () -> new Person(null, "Ada", null, Gender.UNKNOWN,
                List.of(), List.of(), List.of(), List.of(), false));
    }

    @Test
    void nameOnlyPersonNeedsNoInventedId() {
        Person person = new Person(null, " Ada ", " Van  Rossum ", Gender.FEMALE,
                List.of(), List.of(), List.of(), List.of(), false);

        assertNull(person.id());
        assertEquals("Ada Van Rossum", person.fullName());
    }

    @Test
    void referenceKeysKeepNameAndIdNamespacesSeparate() {
        Reference name = new Reference(Reference.Kind.NAME, " Ada\u00a0 Van Rossum ");
        assertEquals("Ada Van Rossum", name.value());
        assertEquals("name:ada van rossum", name.key());
        assertNotEquals(new Reference(Reference.Kind.ID, "P2").key(),
                new Reference(Reference.Kind.NAME, "P2").key());
        assertThrows(NullPointerException.class, () -> new Reference(Reference.Kind.ID, " "));
    }

    @Test
    void relationTagsAndInversesUseTheTargetRole() {
        assertEquals("father", Relation.PARENT.xmlTag(Gender.MALE));
        assertEquals("mother", Relation.PARENT.xmlTag(Gender.FEMALE));
        assertEquals("brother", Relation.SIBLING.xmlTag(Gender.MALE));
        assertEquals("sister", Relation.SIBLING.xmlTag(Gender.FEMALE));
        assertEquals("sibling", Relation.SIBLING.xmlTag(Gender.UNKNOWN));
        assertEquals(Relation.CHILD, Relation.PARENT.inverse());
        assertEquals(Relation.PARENT, Relation.CHILD.inverse());
        assertEquals(Relation.SPOUSE, Relation.SPOUSE.inverse());
    }

    @Test
    void aggregateRetainsConflictingClaimsAndDeduplicatesRepeatedValues() {
        TemporaryRecord first = new TemporaryRecord(2);
        first.addId("P1");
        first.addFirstName("Mary Jane");
        first.addFullName("Mary Jane van Dyke");
        first.addGender(Gender.FEMALE);
        first.addCount(Relation.CHILD, 0);
        FamilyLink sibling = new FamilyLink(new Reference(Reference.Kind.ID, "P2"), Gender.UNKNOWN);
        first.addLink(Relation.SIBLING, sibling);
        TemporaryRecord second = new TemporaryRecord(3);
        second.addId("P1");
        second.addGender(Gender.MALE);
        second.addCount(Relation.CHILD, 2);
        second.addLink(Relation.SIBLING, sibling);
        second.markWithoutSpouse();

        UncleanPerson person = new UncleanPerson("P1");
        person.merge(first);
        person.merge(second);

        assertEquals(new UncleanPerson.Name("Mary Jane", "van Dyke"), person.name());
        assertEquals(Set.of("Mary Jane van Dyke"), person.nameAliases());
        assertEquals(Set.of(Gender.MALE, Gender.FEMALE), person.genders());
        assertEquals(Set.of(0, 2), person.counts(Relation.CHILD));
        assertEquals(Set.of(sibling), person.links(Relation.SIBLING));
        assertTrue(person.explicitlyWithoutSpouse());
        assertThrows(UnsupportedOperationException.class, () -> first.links(Relation.SIBLING).clear());
        assertThrows(IllegalArgumentException.class, () -> new UncleanPerson("P9").merge(first));
    }
}
