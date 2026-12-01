package com.dept.addons.core.audit.query;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.audit.AuditFocus;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.jcr.Node;
import javax.jcr.RepositoryException;
import javax.jcr.Session;
import org.apache.sling.testing.mock.jcr.MockJcr;
import org.apache.sling.testing.mock.jcr.MockQueryResult;
import org.apache.sling.testing.mock.sling.ResourceResolverType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * The mock evaluates no JCR-SQL2: the statements and what is done with the rows are checked here; that Oak answers each
 * statement with its index was checked on an instance, and is checked again by every run.
 */
@ExtendWith(AemContextExtension.class)
class AuditQueriesTest {

    private final AemContext context = new AemContext(ResourceResolverType.JCR_MOCK);
    private final List<String> statements = new ArrayList<String>();
    private boolean indexReady = true;
    private int pagesPerFolder = 3;

    private Session repository() throws RepositoryException {
        final Session session = context.resourceResolver().adaptTo(Session.class);
        final Node root = session.getRootNode();
        final Node own = root.addNode("plan-own");
        own.setProperty("plan", "/* lucene:x indexDefinition: /oak:index/dept.componentAudit-custom-1 */");
        final Node pages = root.addNode("plan-pages");
        pages.setProperty("plan", "/* lucene:cqPageLucene indexDefinition: /oak:index/cqPageLucene */");
        final Node traversal = root.addNode("plan-traversal");
        traversal.setProperty("plan", "/* traverse \"/content//*\" */");
        final List<Node> rows = new ArrayList<Node>();
        for (int i = 0; i < 100; i++) {
            rows.add(root.addNode("page" + i));
        }
        MockJcr.addQueryResultHandler(session, query -> {
            String statement = query.getStatement();
            statements.add(statement);
            if (statement.startsWith("EXPLAIN")) {
                Node plan = !indexReady ? traversal : statement.contains("[cq:Page] AS p") ? pages : own;
                return new MockQueryResult(Collections.singletonList(plan), Collections.singletonList("plan"));
            }
            return new MockQueryResult(rows.subList(0, pagesPerFolder));
        });
        return session;
    }

    private static AuditRequest request(AuditFocus focus, String... folders) {
        AuditRequest.Builder b = AuditRequest.builder(focus, "u").project("brand-a");
        for (String folder : folders) {
            b.contentRoot(folder);
        }
        return b.build(AuditLimits.DEFAULTS);
    }

    @Test
    void everyStatementForbidsTraversalAndOnlyOursNameOurIndex() {
        for (AuditQuery query : AuditQuery.values()) {
            String statement = AuditQueries.statement(query, "/content/brand-a");
            assertTrue(statement.contains("ISDESCENDANTNODE("), statement);
            assertTrue(statement.contains("'/content/brand-a'"), statement);
            assertTrue(statement.contains("TRAVERSAL FAIL)"), statement);
            assertEquals(query.getIndex().equals(AuditQuery.OWN_INDEX), statement.contains("INDEX TAG componentAudit"), statement);
            for (String binding : query.getBindings()) {
                assertTrue(statement.contains("$" + binding), statement);
            }
        }
    }

    @Test
    void onlyAPlainContentFolderCanBeWrittenIntoAStatement() {
        for (String bad : new String[] {"/content/a'b", "/content/a') OR ('1'='1", "/content/a b", "/apps/x", "/content/../var",
                "/content", "", null}) {
            assertThrows(IllegalArgumentException.class, () -> AuditQueries.statement(AuditQuery.PAGES, bad), String.valueOf(bad));
        }
    }

    @Test
    void countingPagesStopsJustPastTheLimit() throws RepositoryException {
        Session session = repository();
        pagesPerFolder = 10;
        assertEquals(10, AuditQueries.countPages(session, "/content/brand-a", 20));
        assertEquals(5, AuditQueries.countPages(session, "/content/brand-a", 4));
    }

    @Test
    void aRunMayStartWhenTheIndexesAnswerAndThePagesFit() throws RepositoryException {
        repository();
        assertNull(new AuditContentCheck(AuditLimits.DEFAULTS).problem(context.resourceResolver(),
                request(AuditFocus.COMPONENT_USAGE, "/content/brand-a")));
        assertEquals(1, statements.stream().filter(s -> !s.startsWith("EXPLAIN")).count());
        assertEquals(3, statements.stream().filter(s -> s.startsWith("EXPLAIN")).count(), "pages and the two usage queries");
    }

    @Test
    void anIndexThatIsNotReadyStopsTheRunBeforeAnythingIsRead() throws RepositoryException {
        repository();
        indexReady = false;
        String problem = new AuditContentCheck(AuditLimits.DEFAULTS).problem(context.resourceResolver(),
                request(AuditFocus.TEMPLATE_USAGE, "/content/brand-a"));
        assertTrue(problem.contains("not ready"), problem);
        assertTrue(statements.stream().allMatch(s -> s.startsWith("EXPLAIN")));
    }

    @Test
    void thePagesOfAllFoldersCountTogether() throws RepositoryException {
        repository();
        AuditRequest two = request(AuditFocus.COMPONENT_USAGE, "/content/brand-a", "/content/brand-b");
        assertNull(new AuditContentCheck(AuditLimits.DEFAULTS.withPages(6)).problem(context.resourceResolver(), two));
        String problem = new AuditContentCheck(AuditLimits.DEFAULTS.withPages(5)).problem(context.resourceResolver(), two);
        assertTrue(problem.contains("more than 5 pages"), problem);
    }

    @Test
    void aFragmentRunChecksEveryQueryItsStageUses() throws RepositoryException {
        repository();
        AuditRequest fragments = AuditRequest.builder(AuditFocus.EXPERIENCE_FRAGMENTS, "u").project("brand-a")
                .contentRoot("/content/brand-a").experienceFragmentRoot("/content/experience-fragments/brand-a")
                .build(AuditLimits.DEFAULTS);
        assertNull(new AuditContentCheck(AuditLimits.DEFAULTS).problem(context.resourceResolver(), fragments));
        assertEquals(4, statements.stream().filter(s -> s.startsWith("EXPLAIN")).count(),
                "pages, resource types, nodes of a type and fragment references");
    }

    @Test
    void codeHealthReadsNoContentSoNothingIsAsked() throws RepositoryException {
        repository();
        assertNull(new AuditContentCheck(AuditLimits.DEFAULTS).problem(context.resourceResolver(), request(AuditFocus.CODE_HEALTH)));
        assertTrue(statements.isEmpty());
    }

    @Test
    void thePageLimitCanOnlyBeLowered() {
        assertEquals(50000, AuditLimits.DEFAULTS.pages);
        assertEquals(50000, AuditLimits.DEFAULTS.withPages(1000000).pages);
        assertEquals(10, AuditLimits.DEFAULTS.withPages(10).pages);
        assertEquals(50000, AuditLimits.of(1, 1, 1).pages);
    }
}
