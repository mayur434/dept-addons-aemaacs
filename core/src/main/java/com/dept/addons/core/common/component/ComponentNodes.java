package com.dept.addons.core.common.component;

import com.day.cq.wcm.api.components.Component;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;

/**
 * What a component defines itself. {@link Component#getLocalResource} follows {@code sling:resourceSuperType}, so it answers
 * "has the component got a dialog", not "does this component hold the dialog"; on a proxy of a Core Component it returns the
 * Core Component's dialog. To tell what is defined here from what is inherited, the child is looked up on the component's own
 * node.
 */
public final class ComponentNodes {

    private ComponentNodes() {
    }

    /** The child node of this component's own repository node, or null when the component does not hold it. */
    public static Resource own(ResourceResolver resolver, Component component, String childName) {
        Resource node = resolver.getResource(component.getPath());
        return node == null ? null : node.getChild(childName);
    }
}
