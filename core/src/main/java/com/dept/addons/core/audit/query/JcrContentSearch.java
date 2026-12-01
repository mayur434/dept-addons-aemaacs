package com.dept.addons.core.audit.query;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import javax.jcr.RepositoryException;
import javax.jcr.Session;
import javax.jcr.Value;
import javax.jcr.query.Query;
import javax.jcr.query.Row;
import javax.jcr.query.RowIterator;

/** {@link ContentSearch} on the JCR query API: values are bound, and no query is unbounded. */
public final class JcrContentSearch implements ContentSearch {

    static final String FACET_COLUMN = "rep:facet(sling:resourceType)";

    private final Session session;

    public JcrContentSearch(Session session) {
        this.session = session;
    }

    @Override
    public boolean find(AuditQuery query, String root, String folder, String value, int most, Consumer<String> each)
            throws RepositoryException {
        String statement = AuditQueries.statement(query, root, folder);
        try {
            Query prepared = AuditQueries.create(session, statement);
            for (String binding : query.getBindings()) {
                prepared.bindValue(binding, session.getValueFactory().createValue(value));
            }
            prepared.setLimit(most + 1L);
            RowIterator rows = prepared.execute().getRows();
            for (int found = 0; rows.hasNext(); found++) {
                Row row = rows.nextRow();
                if (found >= most) {
                    return false;
                }
                each.accept(row.getPath());
            }
            return true;
        } catch (RepositoryException | RuntimeException e) {
            throw readLimit(e);
        }
    }

    @Override
    public Map<String, Long> resourceTypes(String root, String folder) throws RepositoryException {
        String statement = AuditQueries.statement(AuditQuery.RESOURCE_TYPES, root, folder);
        try {
            RowIterator rows = AuditQueries.create(session, statement).execute().getRows();
            Map<String, Long> types = new LinkedHashMap<String, Long>();
            // every row carries the same counts of the whole result: the first one says it all
            Value facets = rows.hasNext() ? rows.nextRow().getValue(FACET_COLUMN) : null;
            if (facets != null) {
                JsonObject counts = new JsonParser().parse(facets.getString()).getAsJsonObject();
                for (Map.Entry<String, JsonElement> count : counts.entrySet()) {
                    types.put(count.getKey(), Long.valueOf(count.getValue().getAsLong()));
                }
            }
            return types;
        } catch (RepositoryException | RuntimeException e) {
            throw readLimit(e);
        }
    }

    /**
     * Oak reports the read limit only by its message. Returns the exception to throw for it; any other failure is thrown on as
     * it is.
     */
    private static RepositoryException readLimit(Exception e) throws RepositoryException {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            String message = String.valueOf(cause.getMessage()).toLowerCase(Locale.ROOT);
            if (message.contains("query read or traversed more than") || message.contains("query read more than")) {
                return new ReadLimitException(e);
            }
        }
        if (e instanceof RepositoryException) {
            throw (RepositoryException) e;
        }
        throw (RuntimeException) e;
    }
}
