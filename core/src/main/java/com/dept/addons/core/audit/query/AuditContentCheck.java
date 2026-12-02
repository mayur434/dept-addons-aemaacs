package com.dept.addons.core.audit.query;

import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.run.ContentCheck;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.jcr.RepositoryException;
import javax.jcr.Session;
import org.apache.sling.api.resource.ResourceResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Before a run reads content: every query it will use is answered by its index (right after an installation an index may
 * still be building), and the selected folders do not hold more pages than one run may read.
 */
public final class AuditContentCheck implements ContentCheck {

    private static final Logger LOG = LoggerFactory.getLogger(AuditContentCheck.class);

    private final AuditLimits limits;

    public AuditContentCheck(AuditLimits limits) {
        this.limits = limits;
    }

    @Override
    public String problem(ResourceResolver resolver, AuditRequest request) throws RepositoryException {
        if (!request.getFocus().readsContent()) {
            return null;
        }
        Session session = resolver.adaptTo(Session.class);
        if (session == null) {
            return "The repository cannot be searched on this instance.";
        }
        List<String> folders = new ArrayList<String>(request.getContentRoots());
        folders.addAll(request.getExperienceFragmentRoots());
        for (AuditQuery query : AuditQuery.values()) {
            if (query.isNeededBy(request.plan()) && !answeredByItsIndex(session, query, folders.get(0))) {
                return "A search index the audit needs is not ready (" + query.getIndex() + "). Right after an installation "
                        + "it may still be building; try again later.";
            }
        }
        int pages = 0;
        for (String folder : folders) {
            if (holdsFolderNotRead(request, folder)) {
                // the pages of what is not read are not counted here: the run counts what it reads, and stops at the same limit
                continue;
            }
            pages += AuditQueries.countPages(session, folder, limits.pages - pages);
            if (pages > limits.pages) {
                return "The selected folders hold more than " + String.format(Locale.ENGLISH, "%,d", Integer.valueOf(limits.pages))
                        + " pages, which is more than one run may read. Choose smaller folders or fewer projects.";
            }
        }
        return null;
    }

    private static boolean holdsFolderNotRead(AuditRequest request, String folder) {
        List<String> inside = new ArrayList<String>(request.getLeaveOutFolders());
        inside.addAll(request.getSampleFolders());
        for (String skipped : inside) {
            if (skipped.startsWith(folder + "/")) {
                return true;
            }
        }
        return false;
    }

    private static boolean answeredByItsIndex(Session session, AuditQuery query, String folder) {
        try {
            return AuditQueries.explain(session, query, folder).contains(query.getIndex());
        } catch (RepositoryException e) {
            // AEM 6.5 refuses even to explain such a query while no index can answer it without traversing
            LOG.info("The query plan of {} is not available yet", query.name(), e);
            return false;
        }
    }
}
