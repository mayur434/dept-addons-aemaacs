package com.dept.addons.core.audit.query;

import static java.util.Arrays.asList;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.jcr.Node;
import javax.jcr.RepositoryException;
import javax.jcr.Session;
import javax.jcr.Value;
import javax.jcr.query.Query;
import javax.jcr.query.RowIterator;
import org.apache.sling.testing.mock.sling.ResourceResolverType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * On an in-memory Oak: that every statement parses, that a bracketed folder means exactly what lies below it, and that values
 * are bound. A property index with the audit's tag stands in for the Lucene index, so the plans and the facets still have to
 * be proven on an instance.
 */
@ExtendWith(AemContextExtension.class)
class JcrContentSearchTest {

    private static final String ODD = "/content/site/it's a page";

    private final AemContext context = new AemContext(ResourceResolverType.JCR_OAK);

    private Session repository() throws RepositoryException {
        Session session = context.resourceResolver().adaptTo(Session.class);
        Node index = session.getNode("/oak:index").addNode("test-audit", "oak:QueryIndexDefinition");
        index.setProperty("type", "property");
        index.setProperty("propertyNames", new Value[] {
                session.getValueFactory().createValue("sling:resourceType", javax.jcr.PropertyType.NAME)});
        index.setProperty("tags", new String[] {"componentAudit"});
        index.setProperty("reindex", true);
        for (String path : new String[] {"/content/site/jcr:content/a", ODD + "/jcr:content/b", ODD + "/jcr:content/c",
                "/content/other/jcr:content/d"}) {
            Node node = session.getRootNode();
            for (String name : path.substring(1).split("/")) {
                node = node.hasNode(name) ? node.getNode(name) : node.addNode(name, "nt:unstructured");
            }
            node.setProperty("sling:resourceType", "a/b");
        }
        session.save();
        return session;
    }

    private static List<String> find(Session session, String folder, int most, boolean expectedComplete) throws RepositoryException {
        List<String> found = new ArrayList<String>();
        boolean complete = new JcrContentSearch(session).find(AuditQuery.NODES_OF_TYPE, "/content/site", folder, "a/b", most,
                found::add);
        assertEquals(expectedComplete, complete);
        Collections.sort(found);
        return found;
    }

    @Test
    void aSearchBelowAFolderOrOneOfItsPartsFindsExactlyThatSubtree() throws RepositoryException {
        Session session = repository();
        assertEquals(asList(ODD + "/jcr:content/b", ODD + "/jcr:content/c", "/content/site/jcr:content/a"),
                find(session, "/content/site", 10, true));
        assertEquals(Collections.singletonList("/content/site/jcr:content/a"), find(session, "/content/site/jcr:content", 10, true));
        assertEquals(asList(ODD + "/jcr:content/b", ODD + "/jcr:content/c"), find(session, ODD, 10, true));
        assertEquals(asList(ODD + "/jcr:content/b", ODD + "/jcr:content/c"), find(session, ODD + "/jcr:content", 2, true));
    }

    @Test
    void aResultLargerThanAskedForIsReportedAsIncomplete() throws RepositoryException {
        Session session = repository();
        assertEquals(2, find(session, "/content/site", 2, false).size());
    }

    @Test
    void theValueIsBoundNotWrittenIntoTheStatement() throws RepositoryException {
        Session session = repository();
        List<String> found = new ArrayList<String>();
        assertTrue(new JcrContentSearch(session).find(AuditQuery.NODES_OF_TYPE, "/content/site", "/content/site",
                "a/b' OR [sling:resourceType] IS NOT NULL OR 'x'='x", 10, found::add));
        assertTrue(found.isEmpty());
    }

    @Test
    void everyStatementParsesForAFolderAndForAPartOfIt() throws RepositoryException {
        Session session = repository();
        for (AuditQuery query : AuditQuery.values()) {
            for (String folder : new String[] {"/content/site", ODD + "/jcr:content"}) {
                // without the option: Oak refuses even to explain a traversal, and there is no Lucene index here
                String statement = AuditQueries.statement(query, "/content/site", folder);
                Query explain = session.getWorkspace().getQueryManager()
                        .createQuery("EXPLAIN " + statement.substring(0, statement.indexOf(" OPTION(")), Query.JCR_SQL2);
                for (String binding : query.getBindings()) {
                    explain.bindValue(binding, session.getValueFactory().createValue("x"));
                }
                assertTrue(explain.execute().getRows().hasNext(), query + " " + folder);
            }
        }
    }

    @Test
    void onlyTheFolderOrAFolderBelowItCanBeSearched() {
        for (String bad : new String[] {"/content/other", "/content/sitex", "/content/site/a]) OR ([x", "/content/site/../x",
                "/content/site//a", "/content/site/a/", "/content/site/a*", null}) {
            assertThrows(IllegalArgumentException.class,
                    () -> AuditQueries.statement(AuditQuery.PAGES, "/content/site", bad), String.valueOf(bad));
        }
        assertThrows(IllegalArgumentException.class,
                () -> AuditQueries.statement(AuditQuery.PAGES, "/content/a'b", "/content/a'b/c"));
        assertFalse(AuditQueries.statement(AuditQuery.PAGES, "/content/site", "/content/site").contains("[/content"));
    }

    @Test
    void aQueryWithoutItsIndexFailsInsteadOfTraversing() throws RepositoryException {
        Session session = repository();
        assertThrows(Exception.class, () -> new JcrContentSearch(session).find(AuditQuery.FRAGMENT_REFERENCES, "/content/site",
                "/content/site", null, 10, path -> { }));
    }

    @Test
    void facetsAreReadFromTheFirstRowAndTheReadLimitIsRecognised() throws RepositoryException {
        Session session = org.mockito.Mockito.mock(Session.class, org.mockito.Mockito.RETURNS_DEEP_STUBS);
        Query query = org.mockito.Mockito.mock(Query.class, org.mockito.Mockito.RETURNS_DEEP_STUBS);
        org.mockito.Mockito.when(session.getWorkspace().getQueryManager().createQuery(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString())).thenReturn(query);
        RowIterator rows = org.mockito.Mockito.mock(RowIterator.class, org.mockito.Mockito.RETURNS_DEEP_STUBS);
        org.mockito.Mockito.when(query.execute().getRows()).thenReturn(rows);
        org.mockito.Mockito.when(rows.hasNext()).thenReturn(true);
        org.mockito.Mockito.when(rows.nextRow().getValue(JcrContentSearch.FACET_COLUMN).getString())
                .thenReturn("{\"a/b\":12,\"/apps/c/d\":3}");
        Map<String, Long> expected = new LinkedHashMap<String, Long>();
        expected.put("a/b", Long.valueOf(12));
        expected.put("/apps/c/d", Long.valueOf(3));
        assertEquals(expected, new JcrContentSearch(session).resourceTypes("/content/site", "/content/site"));

        org.mockito.Mockito.when(rows.hasNext()).thenThrow(new UnsupportedOperationException(
                "The query read or traversed more than 100000 nodes. To avoid affecting other tasks, processing was stopped."));
        assertThrows(ContentSearch.ReadLimitException.class,
                () -> new JcrContentSearch(session).resourceTypes("/content/site", "/content/site"));
        assertThrows(ContentSearch.ReadLimitException.class, () -> new JcrContentSearch(session)
                .find(AuditQuery.PAGES, "/content/site", "/content/site", null, 10, path -> { }));
    }
}
