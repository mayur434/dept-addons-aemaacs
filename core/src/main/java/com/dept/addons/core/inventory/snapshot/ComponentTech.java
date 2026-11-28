package com.dept.addons.core.inventory.snapshot;

import com.dept.addons.core.common.component.DialogField;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What a component's own definition says about it, for the detail page: the chain of components it is built on, how it behaves
 * in the editor, the files it is made of, its other properties and the options of its design dialog. Everything is read from
 * the component's nodes at run time and carried in {@code library.json}; there are no repository paths other than the resource
 * type spelling (without /apps or /libs), no users and no dates of edits, so nothing here identifies a person or the code layout
 * beyond what the resource type already says.
 */
public final class ComponentTech {

    public static final ComponentTech NONE = new ComponentTech(new ArrayList<ChainNode>(), new ArrayList<String>(), new ArrayList<String>(),
            false, "", "", false, "", new ArrayList<NameValue>(), new ArrayList<Part>(), new ArrayList<NameValue>(), new ArrayList<DialogField>(), "");

    /** One component of the chain, from the component itself (first) up to the root it is built on. */
    public static final class ChainNode {
        public final String resourceType;
        public final String title;
        public final String description;
        /** project, app, core or platform. */
        public final String origin;
        /** The app folder name for project and app, else empty. */
        public final String originName;
        public final String group;
        public final boolean container;
        public final boolean ownDialog;
        public final boolean ownDesignDialog;
        public final boolean ownEditConfig;
        public final List<String> scripts;
        public final List<String> clientLibraries;
        /** The super type this node names but the repository cannot resolve; empty when it resolved or there is none. */
        public final String unresolvedSuperType;

        public ChainNode(String resourceType, String title, String description, String origin, String originName, String group,
                boolean container, boolean ownDialog, boolean ownDesignDialog, boolean ownEditConfig, List<String> scripts,
                List<String> clientLibraries, String unresolvedSuperType) {
            this.resourceType = resourceType;
            this.title = title;
            this.description = description;
            this.origin = origin;
            this.originName = originName;
            this.group = group;
            this.container = container;
            this.ownDialog = ownDialog;
            this.ownDesignDialog = ownDesignDialog;
            this.ownEditConfig = ownEditConfig;
            this.scripts = Collections.unmodifiableList(new ArrayList<String>(scripts));
            this.clientLibraries = Collections.unmodifiableList(new ArrayList<String>(clientLibraries));
            this.unresolvedSuperType = unresolvedSuperType;
        }
    }

    /** A name and a value, both text. */
    public static final class NameValue {
        public final String name;
        public final String value;

        public NameValue(String name, String value) {
            this.name = name;
            this.value = value;
        }
    }

    /** A file or folder that belongs to the component. kind: script, clientlib, dialog, design-dialog, edit-config, child-edit-config, template, other. */
    public static final class Part {
        public final String name;
        public final String kind;
        public final String detail;

        public Part(String name, String kind, String detail) {
            this.name = name;
            this.kind = kind;
            this.detail = detail;
        }
    }

    public final List<ChainNode> chain;
    public final List<String> allowedParents;
    public final List<String> allowedChildren;
    public final boolean inplaceEditing;
    public final String htmlTag;
    public final String cellName;
    public final boolean noDecoration;
    /** The resource type of the component that holds the author dialog when it is not this one; empty when the dialog is its own or there is none. */
    public final String dialogFrom;
    public final List<NameValue> editConfig;
    public final List<Part> parts;
    public final List<NameValue> properties;
    public final List<DialogField> designFields;
    /** Same idea for the design dialog. */
    public final String designDialogFrom;

    public ComponentTech(List<ChainNode> chain, List<String> allowedParents, List<String> allowedChildren, boolean inplaceEditing,
            String htmlTag, String cellName, boolean noDecoration, String dialogFrom, List<NameValue> editConfig, List<Part> parts,
            List<NameValue> properties, List<DialogField> designFields, String designDialogFrom) {
        this.chain = Collections.unmodifiableList(new ArrayList<ChainNode>(chain));
        this.allowedParents = Collections.unmodifiableList(new ArrayList<String>(allowedParents));
        this.allowedChildren = Collections.unmodifiableList(new ArrayList<String>(allowedChildren));
        this.inplaceEditing = inplaceEditing;
        this.htmlTag = htmlTag;
        this.cellName = cellName;
        this.noDecoration = noDecoration;
        this.dialogFrom = dialogFrom;
        this.editConfig = Collections.unmodifiableList(new ArrayList<NameValue>(editConfig));
        this.parts = Collections.unmodifiableList(new ArrayList<Part>(parts));
        this.properties = Collections.unmodifiableList(new ArrayList<NameValue>(properties));
        this.designFields = Collections.unmodifiableList(new ArrayList<DialogField>(designFields));
        this.designDialogFrom = designDialogFrom;
    }
}
