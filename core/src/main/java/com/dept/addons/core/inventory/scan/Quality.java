package com.dept.addons.core.inventory.scan;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The quality score: author dialog 35, README 30, thumbnail 20, version 15, so 100 in all. (The owner and the lifecycle status of the
 * extension's score are gone with those two properties, and their 30 points went to what is left.) Grades: A from 90, B 80, C 70,
 * D 60, otherwise F.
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

    public static Quality of(boolean dialog, boolean readme, boolean thumbnail, String version) {
        int score = 0;
        List<String> missing = new ArrayList<String>();
        if (dialog) {
            score += 35;
        } else {
            missing.add("author dialog");
        }
        if (readme) {
            score += 30;
        } else {
            missing.add("README documentation");
        }
        if (thumbnail) {
            score += 20;
        } else {
            missing.add("thumbnail");
        }
        if (!version.isEmpty()) {
            score += 15;
        } else {
            missing.add("version");
        }
        return new Quality(score, grade(score), missing);
    }

    static String grade(int score) {
        return score >= 90 ? "A" : score >= 80 ? "B" : score >= 70 ? "C" : score >= 60 ? "D" : "F";
    }
}
