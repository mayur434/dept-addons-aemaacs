package com.dept.addons.core.audit.content;

import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.common.validation.PathPolicy;
import java.util.ArrayList;
import java.util.List;

/**
 * What the searches of a run must not look into: the folders left out, and the folders read as a sample (a few of their
 * pages are read on their own, see {@link Samples}). A search below a folder that has such a folder inside it is split
 * along the way to it, so the folder itself is never searched.
 */
final class Scope {

    private final List<String> skipped = new ArrayList<String>();
    /** Folders inside a sampled folder that are searched all the same: where the pages that stand for it are. */
    private volatile List<String> searchedAnyway = new ArrayList<String>();

    Scope(AuditRequest request) {
        skipped.addAll(request.getLeaveOutFolders());
        skipped.addAll(request.getSampleFolders());
    }

    /** The folders of the sampled pages: they are searched although they lie inside a folder that is not. */
    void searchAnyway(List<String> folders) {
        searchedAnyway = new ArrayList<String>(folders);
    }

    /** True when the path is a folder that is not searched, or is inside one. */
    boolean excludes(String path) {
        for (String folder : searchedAnyway) {
            if (PathPolicy.isUnder(path, folder)) {
                return false;
            }
        }
        for (String folder : skipped) {
            if (PathPolicy.isUnder(path, folder)) {
                return true;
            }
        }
        return false;
    }

    /** True when a folder that is not searched lies inside this one, so that one search of it would read that folder too. */
    boolean hasSkippedBelow(String folder) {
        for (String skip : skipped) {
            if (!skip.equals(folder) && PathPolicy.isUnder(skip, folder)) {
                return true;
            }
        }
        return false;
    }
}
