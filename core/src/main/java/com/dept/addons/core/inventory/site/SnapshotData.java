package com.dept.addons.core.inventory.site;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The library as the pages read it back from {@code library.json}. The shapes mirror what {@code SnapshotBuilder} writes (a
 * round-trip test keeps them in step); Gson fills the public fields from the JSON and ignores what it does not know, so a minor
 * schema change that only adds fields does not break reading.
 */
public final class SnapshotData {

    /** library.json: the library's own settings, the state of each project and every component. */
    public static final class Document {
        public String schemaVersion = "";
        public String generatedAt = "";
        public Library library = new Library();
        public String settingsHash = "";
        public int componentCount;
        public List<ProjectState> projects = new ArrayList<ProjectState>();
        public List<Component> components = new ArrayList<Component>();
    }

    public static final class Library {
        public String title = "";
        public String description = "";
        public String whereUsed = "published";
        /** The sections the detail page carries (business, authors, tech); a library written without the option carries all. */
        public List<String> detailSections = new ArrayList<String>(Arrays.asList("business", "authors", "tech"));
    }

    public static final class ProjectState {
        public String name = "";
        public String state = "";
        public int components;
        public String message = "";
        public String assetRoot = "";
    }

    public static final class Field {
        public String name = "";
        public String label = "";
        public String type = "";
        public boolean required;
        public String tab = "";
        public String description = "";
        public String dataType = "";
        public boolean dataTypeDeclared;
        public String defaultValue = "";
        public String validation = "";
        public String placeholder = "";
        public String limits = "";
        public boolean multiple;
        public List<Option> options = new ArrayList<Option>();
    }

    public static final class Option {
        public String text = "";
        public String value = "";
        public boolean selected;
    }

    public static final class NameValue {
        public String name = "";
        public String value = "";
    }

    public static final class Part {
        public String name = "";
        public String kind = "";
        public String detail = "";
    }

    public static final class ChainNode {
        public String resourceType = "";
        public String title = "";
        public String description = "";
        public String origin = "";
        public String originName = "";
        public String group = "";
        public boolean container;
        public boolean ownDialog;
        public boolean ownDesignDialog;
        public boolean ownEditConfig;
        public List<String> scripts = new ArrayList<String>();
        public List<String> clientLibraries = new ArrayList<String>();
        public String unresolvedSuperType = "";
    }

    /** What the component's own definition says (library.json schema 1.1 and later). */
    public static final class Tech {
        public List<ChainNode> chain = new ArrayList<ChainNode>();
        public List<String> allowedParents = new ArrayList<String>();
        public List<String> allowedChildren = new ArrayList<String>();
        public boolean inplaceEditing;
        public String htmlTag = "";
        public String cellName = "";
        public boolean noDecoration;
        public String dialogFrom = "";
        public String designDialogFrom = "";
        public List<NameValue> editConfig = new ArrayList<NameValue>();
        public List<NameValue> properties = new ArrayList<NameValue>();
        public List<Part> parts = new ArrayList<Part>();
        public List<Field> designFields = new ArrayList<Field>();
    }

    /** One component, with everything the listing and its detail page need. */
    public static final class Component {
        public String key = "";
        public String project = "";
        public String name = "";
        public String resourceType = "";
        public String title = "";
        public String description = "";
        public String group = "";
        public String category = "";
        public String categoryKey = "";
        public String subCategory = "";
        public String superType = "";
        public String owner = "";
        public String status = "";
        public String qualityGrade = "";
        public boolean hasDialog;
        public boolean documented;
        public int qualityScore;
        public int usageCount;
        public long createdAt;
        public long updatedAt;
        public boolean container;
        public boolean dialogInherited;
        public boolean hasEditConfig;
        public boolean hasDesignDialog;
        public String version = "";
        public List<String> tags = new ArrayList<String>();
        public List<String> qualityMissing = new ArrayList<String>();
        public List<Field> dialog = new ArrayList<Field>();
        public Tech tech = new Tech();
    }

    public static final class PageUse {
        public String path = "";
        public String title = "";
    }

    /** One entry of a usage file. */
    public static final class Usage {
        public int total;
        public List<PageUse> pages = new ArrayList<PageUse>();
    }

    public final Document document;
    public final List<Component> components;

    SnapshotData(Document document) {
        this.document = document;
        this.components = Collections.unmodifiableList(document.components == null ? new ArrayList<Component>() : document.components);
    }

    public Library library() {
        return document.library;
    }

    public ProjectState project(String name) {
        for (ProjectState p : document.projects) {
            if (p.name.equals(name)) {
                return p;
            }
        }
        return null;
    }
}
