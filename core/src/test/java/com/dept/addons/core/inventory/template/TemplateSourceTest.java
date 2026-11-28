package com.dept.addons.core.inventory.template;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class TemplateSourceTest {

    @Test
    void valuesAreReadInThePackagesNotation() {
        assertEquals(Boolean.TRUE, TemplateSource.value("{Boolean}true", "t"));
        assertEquals(Long.valueOf(1), TemplateSource.value("{Long}1", "t"));
        assertEquals(Double.valueOf(1.5), TemplateSource.value("{Double}1.5", "t"));
        assertEquals("plain", TemplateSource.value("plain", "t"));
        assertEquals("[not an array", TemplateSource.value("\\[not an array", "t"));
        assertArrayEquals(new String[] {"a", "b/c"}, (String[]) TemplateSource.value("[a,b/c]", "t"));
        assertArrayEquals(new String[] {"/content/x(/.*)?"}, (String[]) TemplateSource.value("[/content/x(/.*)?]", "t"));
        assertArrayEquals(new String[] {"a,b", "c"}, (String[]) TemplateSource.value("[a\\,b,c]", "t"));
        assertArrayEquals(new String[0], (String[]) TemplateSource.value("[]", "t"));
    }

    @Test
    void aKindOfValueItDoesNotKnowFailsLoudly() {
        assertThrows(IllegalStateException.class, () -> TemplateSource.value("{Date}2026-01-01T00:00:00.000Z", "t"));
        assertThrows(IllegalStateException.class, () -> TemplateSource.value("{Long}one", "t"));
    }

    @Test
    void theShippedTemplateHasTheFrozenStructure() {
        TemplateSource.Node t = TemplateSource.template();
        assertEquals("component-library", t.name);
        assertEquals("cq:Template", t.props.get("jcr:primaryType"));
        TemplateSource.Node root = t.child("structure").child("jcr:content").child("root");
        assertNotNull(root);
        assertEquals(Arrays.asList("hero", "library", "footer"), root.children.stream().map(c -> c.name).collect(Collectors.toList()));
        assertEquals(Boolean.TRUE, root.child("hero").props.get("editable"));
        assertEquals(Boolean.TRUE, root.child("footer").props.get("editable"));
        assertNotNull(t.child("initial"));
        assertEquals("dept-addons/components/container/policy_hero",
                t.child("policies").child("jcr:content").child("root").child("hero").props.get("cq:policy"));
        assertTrue(TemplateSource.version() >= 1);
    }

    @Test
    void theShippedPoliciesStyleTheTopAndTheFooter() {
        TemplateSource.Node components = TemplateSource.policies().child("dept-addons").child("components");
        assertEquals("dept-lib-slot dept-lib-slot--hero", components.child("container").child("policy_hero").props.get("cq:styleDefaultClasses"));
        assertEquals("dept-lib-slot dept-lib-slot--footer", components.child("container").child("policy_footer").props.get("cq:styleDefaultClasses"));
        assertNotNull(components.child("page").child("policy"));
    }

    /**
     * The bundle reads exactly the definition files that exist in the content package: a file added to the package but not to
     * the reader would never reach an existing install, so this fails the build until the reader lists it.
     */
    @Test
    void theReaderListsEveryDefinitionFileOfThePackage() throws IOException {
        Path wcm = Paths.get("..", "ui.content", "src", "main", "content", "jcr_root", "conf", "dept-addons", "settings", "wcm");
        Set<String> inPackage;
        try (Stream<Path> walk = Files.walk(wcm)) {
            inPackage = walk.filter(p -> p.getFileName().toString().equals(".content.xml"))
                    .map(p -> wcm.relativize(p).toString().replace('\\', '/')).collect(Collectors.toSet());
        }
        Set<String> listed = new HashSet<String>(Arrays.asList(TemplateSource.FILES));
        assertTrue(inPackage.containsAll(listed), "listed but not in the package: " + minus(listed, inPackage));
        // the two folder definitions (wcm and templates) carry nothing to apply
        Set<String> unread = minus(inPackage, listed);
        unread.remove(".content.xml");
        unread.remove("templates/.content.xml");
        assertTrue(unread.isEmpty(), "in the package but not read by TemplateSource.FILES: " + unread);
    }

    private static Set<String> minus(Set<String> a, Set<String> b) {
        Set<String> out = new HashSet<String>(a);
        out.removeAll(b);
        return out;
    }
}
