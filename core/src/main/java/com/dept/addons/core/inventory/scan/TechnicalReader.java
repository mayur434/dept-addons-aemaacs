package com.dept.addons.core.inventory.scan;

import com.day.cq.wcm.api.components.Component;
import com.dept.addons.core.common.component.ComponentNodes;
import com.dept.addons.core.common.component.DialogField;
import com.dept.addons.core.common.component.DialogReader;
import com.dept.addons.core.common.run.RunBudget;
import com.dept.addons.core.common.util.ResourceTypes;
import com.dept.addons.core.inventory.snapshot.ComponentTech;
import com.dept.addons.core.inventory.snapshot.ComponentTech.ChainNode;
import com.dept.addons.core.inventory.snapshot.ComponentTech.NameValue;
import com.dept.addons.core.inventory.snapshot.ComponentTech.Part;
import com.dept.addons.core.inventory.snapshot.Redactor;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.TreeMap;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ValueMap;

/**
 * Reads what a component's own nodes say about it: the chain of components it is built on (each with where it comes from and what
 * it defines itself), its editor behaviour, the files it is made of, its other properties and the options of its design dialog.
 * The chain is the AEM {@link Component} API's own view ({@code getSuperComponent} follows {@code sling:resourceSuperType}
 * through the search path), so it includes Core Components and platform components, not just the project's. Users and edit
 * dates are never read; paths are written as resource types (without /apps or /libs).
 */
public final class TechnicalReader {

    static final int MAX_CHAIN = 10;
    static final int MAX_PROPERTIES = 60;
    static final int MAX_PARTS = 40;
    static final int MAX_VALUE = 240;
    private static final String[] SCRIPT_EXTENSIONS = {".html", ".jsp", ".jspx", ".js", ".ecma"};
    private static final String[] NOISE_PREFIXES = {"jcr:primaryType", "jcr:mixinTypes", "jcr:uuid", "jcr:created", "jcr:lastModified",
        "jcr:isCheckedOut", "jcr:baseVersion", "jcr:predecessors", "jcr:versionHistory", "cq:lastModified", "cq:lastReplicat", "cq:lastRolledout",
        "cq:lastPublished", "cq:lastUnpublished"};

    private TechnicalReader() {
    }

    public static ComponentTech read(ResourceResolver resolver, Component c, String project, DialogReader.Found dialog, RunBudget budget) {
        List<Component> components = new ArrayList<Component>();
        List<ChainNode> chain = new ArrayList<ChainNode>();
        Component current = c;
        for (int depth = 0; current != null && depth < MAX_CHAIN; depth++) {
            budget.checkpoint();
            components.add(current);
            chain.add(node(resolver, current, project));
            current = current.getSuperComponent();
        }

        List<String> parents = firstStrings(components, "allowedParents");
        List<String> children = firstStrings(components, "allowedChildren");
        String htmlTag = htmlTag(resolver, components);
        Resource editConfig = firstLocal(resolver, components, "cq:editConfig");
        boolean inplace = editConfig != null && editConfig.getChild("cq:inplaceEditing") != null
                && editConfig.getChild("cq:inplaceEditing").getValueMap().get("cq:active", false);
        String dialogFrom = dialog != null && !dialog.own ? ResourceTypes.normalise(dialog.fromType) : "";

        DialogReader.Found design = DialogReader.findDesign(resolver, c);
        List<DialogField> designFields = design == null ? new ArrayList<DialogField>() : DialogReader.fields(design.dialog, budget);
        String designFrom = design != null && !design.own ? ResourceTypes.normalise(design.fromType) : "";

        Resource own = resolver.getResource(c.getPath());
        return new ComponentTech(chain, parents, children, inplace, htmlTag, firstString(components, "cq:cellName"), firstBoolean(components, "cq:noDecoration"), dialogFrom,
                editConfig(resolver, editConfig, c, components), parts(own, budget), properties(c.getProperties()), designFields, designFrom);
    }

    // ------------------------------------------------------------------ chain

    static ChainNode node(ResourceResolver resolver, Component comp, String project) {
        Resource r = resolver.getResource(comp.getPath());
        String[] origin = origin(comp.getPath(), project);
        List<String> scripts = new ArrayList<String>();
        List<String> libs = new ArrayList<String>();
        if (r != null) {
            for (Resource child : r.getChildren()) {
                String name = child.getName();
                String type = child.getValueMap().get("jcr:primaryType", "");
                if ("nt:file".equals(type) && isScript(name)) {
                    scripts.add(name);
                } else if ("cq:ClientLibraryFolder".equals(type)) {
                    libs.addAll(categories(child));
                } else if (!"cq:Component".equals(type)) {
                    for (Resource nested : child.getChildren()) {
                        if ("cq:ClientLibraryFolder".equals(nested.getValueMap().get("jcr:primaryType", ""))) {
                            libs.addAll(categories(nested));
                        }
                    }
                }
            }
        }
        Collections.sort(scripts);
        String rawSuper = comp.getProperties().get("sling:resourceSuperType", "");
        String unresolved = !rawSuper.isEmpty() && comp.getSuperComponent() == null ? ResourceTypes.normalise(rawSuper) : "";
        String title = comp.getTitle();
        String description = comp.getDescription();
        String group = comp.getComponentGroup();
        return new ChainNode(ResourceTypes.normalise(comp.getResourceType()), title == null || title.isEmpty() ? comp.getName() : Redactor.clean(title),
                description == null ? "" : Redactor.clean(description), origin[0], origin[1], group == null ? "" : group, comp.isContainer(),
                r != null && r.getChild("cq:dialog") != null, r != null && r.getChild("cq:design_dialog") != null,
                r != null && r.getChild("cq:editConfig") != null, scripts, libs, unresolved);
    }

    /** project, app, core or platform, and the app folder name for the first two. */
    static String[] origin(String path, String project) {
        if (path.startsWith("/apps/")) {
            String rest = path.substring("/apps/".length());
            int slash = rest.indexOf('/');
            String app = slash < 0 ? rest : rest.substring(0, slash);
            return new String[] {app.equals(project) ? "project" : "app", app};
        }
        if (path.startsWith("/libs/core/")) {
            return new String[] {"core", ""};
        }
        return new String[] {"platform", ""};
    }

    private static boolean isScript(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        for (String ext : SCRIPT_EXTENSIONS) {
            if (lower.endsWith(ext)) {
                return true;
            }
        }
        return false;
    }

    private static List<String> categories(Resource clientlib) {
        List<String> out = new ArrayList<String>();
        String[] cats = clientlib.getValueMap().get("categories", String[].class);
        if (cats != null) {
            for (String cat : cats) {
                out.add(cat);
            }
        }
        return out;
    }

    // -------------------------------------------------------------- behaviour

    private static List<String> firstStrings(List<Component> components, String property) {
        for (Component comp : components) {
            String[] values = comp.getProperties().get(property, String[].class);
            if (values != null && values.length > 0) {
                List<String> out = new ArrayList<String>();
                for (String v : values) {
                    out.add(v.startsWith("/") ? ResourceTypes.normalise(v) : v);
                }
                return out;
            }
        }
        return new ArrayList<String>();
    }

    /** The value of a property on the component or, if it does not set it, the nearest component above that does. */
    private static String firstString(List<Component> components, String property) {
        for (Component comp : components) {
            String v = comp.getProperties().get(property, String.class);
            if (v != null && !v.isEmpty()) {
                return v;
            }
        }
        return "";
    }

    private static boolean firstBoolean(List<Component> components, String property) {
        for (Component comp : components) {
            Boolean v = comp.getProperties().get(property, Boolean.class);
            if (v != null) {
                return v.booleanValue();
            }
        }
        return false;
    }

    private static Resource firstLocal(ResourceResolver resolver, List<Component> components, String name) {
        for (Component comp : components) {
            Resource r = ComponentNodes.own(resolver, comp, name);
            if (r != null) {
                return r;
            }
        }
        return null;
    }

    /** The wrapper element the component is rendered in: {@code section.hero}, or empty when it uses the default. */
    private static String htmlTag(ResourceResolver resolver, List<Component> components) {
        Resource tag = firstLocal(resolver, components, "cq:htmlTag");
        if (tag == null) {
            return "";
        }
        ValueMap vm = tag.getValueMap();
        String name = vm.get("cq:tagName", "div");
        String css = vm.get("class", "");
        return name + (css.isEmpty() ? "" : "." + css.trim().replaceAll("\\s+", "."));
    }

    private static List<NameValue> editConfig(ResourceResolver resolver, Resource config, Component c, List<Component> components) {
        List<NameValue> out = new ArrayList<NameValue>();
        if (config == null) {
            return out;
        }
        if (ComponentNodes.own(resolver, c, "cq:editConfig") == null) {
            for (Component comp : components) {
                if (ComponentNodes.own(resolver, comp, "cq:editConfig") != null) {
                    out.add(new NameValue("Defined by", ResourceTypes.normalise(comp.getResourceType())));
                    break;
                }
            }
        }
        Map<String, Object> props = new TreeMap<String, Object>(config.getValueMap());
        for (Map.Entry<String, Object> e : props.entrySet()) {
            if (isNoise(e.getKey())) {
                continue;
            }
            String v = format(e.getValue());
            if (v != null) {
                out.add(new NameValue(e.getKey(), v));
            }
        }
        for (Resource child : config.getChildren()) {
            String name = child.getName();
            ValueMap vm = child.getValueMap();
            if ("cq:dropTargets".equals(name)) {
                List<String> names = new ArrayList<String>();
                for (Resource t : child.getChildren()) {
                    names.add(t.getName());
                }
                out.add(new NameValue("Drop targets", names.isEmpty() ? "none" : String.join(", ", names)));
            } else if ("cq:inplaceEditing".equals(name)) {
                out.add(new NameValue("In-place editing", (vm.get("cq:active", false) ? "on" : "off")
                        + (vm.get("cq:editorType", "").isEmpty() ? "" : ", editor " + vm.get("cq:editorType", ""))));
            } else if ("cq:listeners".equals(name)) {
                for (Map.Entry<String, Object> e : new TreeMap<String, Object>(vm).entrySet()) {
                    String v = isNoise(e.getKey()) ? null : format(e.getValue());
                    if (v != null) {
                        out.add(new NameValue("Listener " + e.getKey(), v));
                    }
                }
            } else if ("cq:formParameters".equals(name)) {
                out.add(new NameValue("Form parameters", String.valueOf(count(child)) + " set"));
            } else {
                out.add(new NameValue(name, "present"));
            }
        }
        return out;
    }

    private static int count(Resource r) {
        int n = 0;
        for (Resource ignored : r.getChildren()) {
            n++;
        }
        return n;
    }

    // ------------------------------------------------------------------ parts

    static List<Part> parts(Resource component, RunBudget budget) {
        List<Part> out = new ArrayList<Part>();
        if (component == null) {
            return out;
        }
        for (Resource child : component.getChildren()) {
            budget.checkpoint();
            if (out.size() >= MAX_PARTS) {
                break;
            }
            String name = child.getName();
            String type = child.getValueMap().get("jcr:primaryType", "");
            if (name.startsWith("rep:") || name.equals("jcr:content")) {
                continue;
            }
            if ("nt:file".equals(type)) {
                String kind = isScript(name) ? "script" : "other";
                String lower = name.toLowerCase(Locale.ROOT);
                out.add(new Part(name, kind, lower.endsWith(".html") ? "HTL script" : lower.endsWith(".jsp") || lower.endsWith(".jspx") ? "JSP script"
                        : lower.endsWith(".js") || lower.endsWith(".ecma") ? "Server-side JavaScript" : "File"));
            } else if ("cq:ClientLibraryFolder".equals(type)) {
                out.add(new Part(name, "clientlib", "Client library: " + String.join(", ", categories(child))));
            } else if ("cq:dialog".equals(name)) {
                out.add(new Part(name, "dialog", "Author dialog"));
            } else if ("cq:design_dialog".equals(name)) {
                out.add(new Part(name, "design-dialog", "Design dialog (template policy)"));
            } else if ("cq:editConfig".equals(name)) {
                out.add(new Part(name, "edit-config", "Editor behaviour"));
            } else if ("cq:childEditConfig".equals(name)) {
                out.add(new Part(name, "child-edit-config", "Editor behaviour of child components"));
            } else if ("cq:template".equals(name)) {
                out.add(new Part(name, "template", "Initial content for new instances"));
            } else if ("cq:htmlTag".equals(name)) {
                out.add(new Part(name, "other", "Wrapper element"));
            } else {
                List<String> nested = new ArrayList<String>();
                for (Resource inner : child.getChildren()) {
                    if ("cq:ClientLibraryFolder".equals(inner.getValueMap().get("jcr:primaryType", ""))) {
                        nested.addAll(categories(inner));
                    }
                }
                if (!nested.isEmpty()) {
                    out.add(new Part(name, "clientlib", "Client library: " + String.join(", ", nested)));
                } else if ("cq:Component".equals(type)) {
                    out.add(new Part(name, "other", "Nested component"));
                } else {
                    out.add(new Part(name, "other", type.isEmpty() ? "Node" : type));
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------------- properties

    static List<NameValue> properties(ValueMap props) {
        List<NameValue> out = new ArrayList<NameValue>();
        Map<String, Object> sorted = new TreeMap<String, Object>(props);
        for (Map.Entry<String, Object> e : sorted.entrySet()) {
            if (out.size() >= MAX_PROPERTIES) {
                break;
            }
            if (isNoise(e.getKey())) {
                continue;
            }
            String v = format(e.getValue());
            if (v != null) {
                out.add(new NameValue(e.getKey(), v));
            }
        }
        return out;
    }

    private static boolean isNoise(String key) {
        for (String prefix : NOISE_PREFIXES) {
            if (key.startsWith(prefix)) {
                return true;
            }
        }
        return key.endsWith("By") && (key.startsWith("jcr:") || key.startsWith("cq:"));
    }

    /** A property value as short text; null for what is not shown (binaries and other objects). */
    static String format(Object value) {
        String text;
        if (value instanceof String) {
            text = (String) value;
        } else if (value instanceof Boolean || value instanceof Number) {
            text = String.valueOf(value);
        } else if (value instanceof Calendar) {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd");
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            text = f.format(((Calendar) value).getTime());
        } else if (value instanceof Object[]) {
            List<String> parts = new ArrayList<String>();
            for (Object o : (Object[]) value) {
                String p = format(o);
                if (p != null) {
                    parts.add(p);
                }
            }
            text = String.join(", ", parts);
        } else {
            return null;
        }
        text = text.startsWith("/apps/") || text.startsWith("/libs/") ? ResourceTypes.normalise(text) : Redactor.clean(text);
        text = text.replaceAll("\\s+", " ").trim();
        return text.length() > MAX_VALUE ? text.substring(0, MAX_VALUE - 1) + "…" : text;
    }

}
