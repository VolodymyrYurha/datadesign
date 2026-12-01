package ch.usi.studysystem.domain.course;

/**
 * What the course list is filtered by. Every field is optional (null = no filter).
 *
 * @param q          search text
 * @param fullText   false: {@code q} must appear in the title (regex). true: MongoDB {@code $text} search over
 *                   title, description and objectives (whole words, stemmed, e.g. "network" finds "networks")
 * @param semester   {@code fall} or {@code spring}
 * @param programId  only courses included in this program, e.g. {@code program:54}
 */
public record CourseFilter(String q, boolean fullText, String semester, String programId) {

    public static CourseFilter none() {
        return new CourseFilter(null, false, null, null);
    }
}
