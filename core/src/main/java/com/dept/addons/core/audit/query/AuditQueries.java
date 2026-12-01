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

    /**
     * The statement for one part of a content folder, used when a folder holds more than one query may read. The folder given
     * by the request passes {@link PathPolicy} as before. A folder below it is a node name the repository itself returned,
     * such as {@code jcr:content}; it is written between square brackets, and no name can hold a bracket.
     *
     * @throws IllegalArgumentException if the folder is not the content folder or a folder below it
     */
    public static String statement(AuditQuery query, String root, String folder) {
        String whole = statement(query, root);
        if (root.equals(folder)) {
            return whole;
        }
        if (folder == null || !folder.startsWith(root + "/")) {
            throw new IllegalArgumentException("Not a folder below " + root + ": " + folder);
        }
        for (String name : folder.substring(root.length() + 1).split("/", -1)) {
            if (!isNodeName(name)) {
                throw new IllegalArgumentException("Not a folder a query may read: " + folder);
            }
        }
        return String.format(query.getTemplate(), "[" + folder + "]");
    }

    private static boolean isNodeName(String name) {
        if (name.isEmpty() || ".".equals(name) || "..".equals(name)) {
            return false;
        }
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c == '[' || c == ']' || c == '*' || c == '|' || Character.isISOControl(c)) {
                return false;
            }
        }
        return true;
    }

    static Query create(Session session, String statement) throws RepositoryException {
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
