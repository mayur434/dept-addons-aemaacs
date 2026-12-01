package com.dept.addons.core.audit.analyse;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * What a run read, as far as it decides which later questions its kept data can answer exactly. Written last of the kept
 * data, so its presence says that the data is complete. Read to judge coverage: it is small, however large the run was.
 */
public final class ReuseFacts {

    public static final String FILE = "reuse-data/facts.json.gz";

    /** The version of the add-on that read the data. */
    public String addonVersion = "";
    /** When the data was read from the repository, ISO-8601: the content, or the component code for a run without content. */
    public String readAt = "";
    /** True when reading the content produced a warning; such warnings belong to exactly the question that was asked. */
    public boolean readWarnings;
    /**
     * True when every configuration the content named is one a run finds for its projects anyway, so the templates and
     * policies of a run do not depend on which of the content it reads.
     */
    public boolean ownConfigurations;
    /** True when every template found is one a run finds for its projects without any page naming it. */
    public boolean ownTemplates;
    /** True when a template holds a type defined under /libs that is not known by name to ship with AEM. */
    public boolean platformTypesInTemplates;
    /** The templates the run found. */
    public Set<String> templates = new LinkedHashSet<String>();
    /** Folders below the request's folders that are pages, as is every folder between: a later run may be narrowed to them. */
    public Set<String> narrowerFolders = new LinkedHashSet<String>();
    /** Projects that hold a component named like one of AEM; the others' classification may depend on them. */
    public List<String> platformLikeProjects = new ArrayList<String>();
}
