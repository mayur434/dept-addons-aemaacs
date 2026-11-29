package com.dept.addons.core.audit.query;

import com.dept.addons.core.common.validation.PathPolicy;
import javax.jcr.RepositoryException;
import javax.jcr.Session;
import javax.jcr.query.Query;
import javax.jcr.query.Row;
import javax.jcr.query.RowIterator;

/** Builds and runs the statements of {@link AuditQuery} through the JCR query API, which binds values. */
public final class AuditQueries {

    private AuditQueries() {
    }

    /**
     * The statement for a folder. Oak accepts no bound value for the folder of {@code ISDESCENDANTNODE}, so it is written into
     * the statement, and only after it passed {@link PathPolicy}, whose allowed characters include no quote.
     *
     * @throws IllegalArgumentException if the folder is not an acceptable content folder
     */
    public static String statement(AuditQuery query, String folder) {
        String problem = PathPolicy.check(folder, PathPolicy.Kind.CONTENT);
        if (problem != null) {
            throw new IllegalArgumentException("Not a folder a query may read: " + folder + " (" + problem + ")");
        }
        return String.format(query.getTemplate(), "'" + folder + "'");
    }

    private static Query create(Session session, String statement) throws RepositoryException {
        return session.getWorkspace().getQueryManager().createQuery(statement, Query.JCR_SQL2);
    }

    /** The plan Oak would use for the query, without running it. */
    public static String explain(Session session, AuditQuery query, String folder) throws RepositoryException {
        Query plan = create(session, "EXPLAIN " + statement(query, folder));
        for (String binding : query.getBindings()) {
            plan.bindValue(binding, session.getValueFactory().createValue("example"));
        }
        RowIterator rows = plan.execute().getRows();
        if (!rows.hasNext()) {
            return "";
        }
        Row row = rows.nextRow();
        return row.getValue("plan") == null ? "" : row.getValue("plan").getString();
    }

    /** The number of pages under the folder, counted only as far as {@code max + 1}. */
    public static int countPages(Session session, String folder, int max) throws RepositoryException {
        Query pages = create(session, statement(AuditQuery.PAGES, folder));
        pages.setLimit(max + 1L);
        RowIterator rows = pages.execute().getRows();
        int found = 0;
        while (found <= max && rows.hasNext()) {
            rows.nextRow();
            found++;
        }
        return found;
    }
}
