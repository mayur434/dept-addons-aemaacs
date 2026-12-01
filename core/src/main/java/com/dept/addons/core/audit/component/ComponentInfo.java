package com.dept.addons.core.audit.component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** One component of a selected project. A plain record, stored as JSON between the stages of a run. */
public final class ComponentInfo {

    /** Path below the project's components folder, such as {@code content/hero}. */
    public String name = "";
    public String title = "";
    public String description = "";
    public String group = "";
    /** Path below /apps, without a leading slash. */
    public String resourceType = "";
    public String superType = "";
    /** Ancestors, closest first. */
    public List<String> superTypeChain = new ArrayList<String>();
    /** The folder under /apps. */
    public String site = "";
    /** The name without version folders, such as {@code teaser} for {@code teaser/v2}. */
    public String baseName = "";
    public String classification = Classification.CUSTOM.getId();
    public String classificationDetail = "";
    /** The closest AEM or Core component in the chain, or the component itself for an overlay. */
    public String ootbBase = "";
    public List<String> customizations = new ArrayList<String>();
    public boolean hasDialog;
    public boolean dialogInherited;
    public boolean hasClassicDialog;
    public boolean hasEditConfig;
    public boolean hasDesignDialog;
    public boolean hasReadme;
    public boolean hasHtl;
    public boolean hasJsp;
    public boolean hasClientLib;
    public int dialogFieldCount;
    public int dialogTabCount;
    public String coreVersionHint = "";
    /** A fingerprint per file of the component folder; empty when the run does not look for duplicates. */
    public Map<String, String> fileHashes = new TreeMap<String, String>();
}
