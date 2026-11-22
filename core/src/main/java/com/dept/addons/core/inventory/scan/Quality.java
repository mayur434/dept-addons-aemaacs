package com.dept.addons.core.inventory.scan;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The extension's quality score (context.md section 4.6): author dialog 25, README 20, thumbnail 15, owner 15, lifecycle
 * status 15, version 10, so 100 in all. Grades: A from 90, B 80, C 70, D 60, otherwise F.
 */
public final class Quality {

    public final int score;
    public final String grade;
    public final List<String> missing;

    private Quality(int score, String grade, List<String> missing) {
        this.score = score;
        this.grade = grade;
        this.missing = Collections.unmodifiableList(missing);
    }

    public static Quality of(boolean dialog, boolean readme, boolean thumbnail, String owner, String status, String version) {
        int score = 0;
        List<String> missing = new ArrayList<String>();
        if (dialog) {
            score += 25;
        } else {
            missing.add("author dialog");
        }
        if (readme) {
            score += 20;
        } else {
            missing.add("README documentation");
        }
        if (thumbnail) {
            score += 15;
        } else {
            missing.add("thumbnail");
        }
        if (!owner.isEmpty()) {
            score += 15;
        } else {
            missing.add("owner");
        }
        if (!status.isEmpty()) {
            score += 15;
        } else {
            missing.add("lifecycle status");
        }
        if (!version.isEmpty()) {
            score += 10;
        } else {
            missing.add("version");
        }
        return new Quality(score, grade(score), missing);
    }

    static String grade(int score) {
        return score >= 90 ? "A" : score >= 80 ? "B" : score >= 70 ? "C" : score >= 60 ? "D" : "F";
    }
}
