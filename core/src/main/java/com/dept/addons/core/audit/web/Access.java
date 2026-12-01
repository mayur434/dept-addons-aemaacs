package com.dept.addons.core.audit.web;

import javax.jcr.RepositoryException;
import javax.jcr.Session;
import org.apache.sling.api.resource.ResourceResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * What the caller may do. Each of the three audit groups is granted one marker node (repoinit), so asking the repository for
 * that permission asks for the group. Full administrators hold every permission and so every role.
 */
final class Access {

    /** Read by all three audit groups: the Tools tile and the console are rendered for whoever may read it. */
    static final String ANY = "/var/dept-addons/audit/access";
    /** Written by the audit administrators only. */
    static final String CONTROL = "/var/dept-addons/audit/control";
    /** Read by the technical readers and the administrators. */
    static final String TECHNICAL = "/var/dept-addons/audit/access-technical";
    /** Read by the business readers and the administrators. */
    static final String BUSINESS = "/var/dept-addons/audit/access-business";

    private static final Logger LOG = LoggerFactory.getLogger(Access.class);

    /** May configure, run, stop, resume and delete. */
    final boolean admin;
    private final boolean technicalReader;
    private final boolean businessReader;

    private Access(boolean admin, boolean technicalReader, boolean businessReader) {
        this.admin = admin;
        this.technicalReader = technicalReader;
        this.businessReader = businessReader;
    }

    static Access of(ResourceResolver caller) {
        Session session = caller.adaptTo(Session.class);
        if (session == null) {
            return new Access(false, false, false);
        }
        return new Access(may(session, CONTROL, Session.ACTION_SET_PROPERTY), may(session, TECHNICAL, Session.ACTION_READ),
                may(session, BUSINESS, Session.ACTION_READ));
    }

    private static boolean may(Session session, String path, String action) {
        try {
            return session.hasPermission(path, action);
        } catch (RepositoryException e) {
            LOG.warn("The permission check failed", e);
            return false;
        }
    }

    boolean any() {
        return admin || technicalReader || businessReader;
    }

    /** May see paths and resource types, and download the workbook of a run. */
    boolean technical() {
        return admin || technicalReader;
    }

    /** Holds the business marker (a business reader or an administrator): results on screen. No file comes with it. */
    boolean businessFile() {
        return admin || businessReader;
    }
}
