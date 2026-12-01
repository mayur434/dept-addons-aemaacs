package com.dept.addons.core.audit.query;

import com.dept.addons.core.audit.AuditStage;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The statements of the audit (scope document, section 9.1). {@code %s} is the folder, filled in by
 * {@link AuditQueries#statement}; {@code $names} are bound values. Our own index is only ever used because a statement
 * names its tag.
 */
public enum AuditQuery {

    /** The pages of a folder, from the index AEM itself uses for pages. */
    PAGES("/oak:index/cqPageLucene", Collections.<AuditStage>emptyList(),
            "SELECT [jcr:path] FROM [cq:Page] AS p WHERE ISDESCENDANTNODE(p, %s) OPTION(TRAVERSAL FAIL)"),

    /** Every resource type under a folder, with how often it occurs (facets). */
    RESOURCE_TYPES(AuditQuery.OWN_INDEX, Arrays.asList(AuditStage.USAGE, AuditStage.FRAGMENTS),
            "SELECT [rep:facet(sling:resourceType)] FROM [nt:unstructured] AS n WHERE ISDESCENDANTNODE(n, %s) "
                    + "AND [sling:resourceType] IS NOT NULL OPTION(INDEX TAG componentAudit, TRAVERSAL FAIL)"),

    /** The content nodes of one resource type. */
    NODES_OF_TYPE(AuditQuery.OWN_INDEX, Arrays.asList(AuditStage.USAGE, AuditStage.FRAGMENTS),
            "SELECT [jcr:path] FROM [nt:unstructured] AS n WHERE ISDESCENDANTNODE(n, %s) "
                    + "AND n.[sling:resourceType] = $type OPTION(INDEX TAG componentAudit, TRAVERSAL FAIL)", "type"),

    /** The pages made from one template. */
    PAGES_OF_TEMPLATE(AuditQuery.OWN_INDEX, Collections.singletonList(AuditStage.TEMPLATES),
            "SELECT [jcr:path] FROM [cq:PageContent] AS c WHERE ISDESCENDANTNODE(c, %s) "
                    + "AND c.[cq:template] = $template OPTION(INDEX TAG componentAudit, TRAVERSAL FAIL)", "template"),

    /** The places that include an Experience Fragment. */
    FRAGMENT_REFERENCES(AuditQuery.OWN_INDEX, Collections.singletonList(AuditStage.FRAGMENTS),
            "SELECT [jcr:path] FROM [nt:unstructured] AS n WHERE ISDESCENDANTNODE(n, %s) "
                    + "AND n.[fragmentVariationPath] IS NOT NULL OPTION(INDEX TAG componentAudit, TRAVERSAL FAIL)");

    static final String OWN_INDEX = "/oak:index/dept.componentAudit-custom-1";

    private final String index;
    private final List<AuditStage> stages;
    private final String template;
    private final List<String> bindings;

    AuditQuery(String index, List<AuditStage> stages, String template, String... bindings) {
        this.index = index;
        this.stages = stages;
        this.template = template;
        this.bindings = Collections.unmodifiableList(Arrays.asList(bindings));
    }

    /** The index that must answer this query. */
    public String getIndex() {
        return index;
    }

    /** Whether a run with these stages may use the query; every run that reads content may use the page list. */
    public boolean isNeededBy(List<AuditStage> plan) {
        return stages.isEmpty() || !Collections.disjoint(stages, plan);
    }

    String getTemplate() {
        return template;
    }

    public List<String> getBindings() {
        return bindings;
    }
}
