package com.dept.addons.core.audit.query;

import java.util.Map;
import java.util.function.Consumer;
import javax.jcr.RepositoryException;

/**
 * Finds content with the statements of {@link AuditQuery}, and nothing else. An interface, so that what is done with the
 * results can be tested on a repository that cannot run the statements.
 */
public interface ContentSearch {

    /** Oak refused a query because it would have read more nodes than one query may read. Ask for a smaller folder. */
    final class ReadLimitException extends RepositoryException {
        private static final long serialVersionUID = 1L;

        public ReadLimitException(Throwable cause) {
            super("The query reads more nodes than one query may read", cause);
        }
    }

    /**
     * Gives the path of every node found below {@code folder}.
     *
     * @param root   a content folder of the request
     * @param folder the root, or a folder below it
     * @param value  the value of the query's binding; null for a query without one
     * @param most   the most rows wanted
     * @return false when there are more rows than {@code most}: the rows given are then only a part of the result
     * @throws ReadLimitException if the repository will not read that much in one query
     */
    boolean find(AuditQuery query, String root, String folder, String value, int most, Consumer<String> each) throws RepositoryException;

    /**
     * The resource types used below {@code folder}, as written in the content, each with its number of nodes, from the facets
     * of the audit index.
     *
     * @throws ReadLimitException if the repository will not read that much in one query
     */
    Map<String, Long> resourceTypes(String root, String folder) throws RepositoryException;
}
