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

/**
 * Before a run reads content: every query it will use is answered by its index (right after an installation an index may
 * still be building), and the selected folders do not hold more pages than one run may read.
 */
public final class AuditContentCheck implements ContentCheck {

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
            if (query.getStage() == null || request.plan().contains(query.getStage())) {
                if (!AuditQueries.explain(session, query, folders.get(0)).contains(query.getIndex())) {
                    return "A search index the audit needs is not ready (" + query.getIndex() + "). Right after an installation "
                            + "it may still be building; try again later.";
                }
            }
        }
        int pages = 0;
        for (String folder : folders) {
            pages += AuditQueries.countPages(session, folder, limits.pages - pages);
            if (pages > limits.pages) {
                return "The selected folders hold more than " + String.format(Locale.ENGLISH, "%,d", Integer.valueOf(limits.pages))
                        + " pages, which is more than one run may read. Choose smaller folders or fewer projects.";
            }
        }
        return null;
    }
}
