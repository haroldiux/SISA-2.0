package bo.edu.unitepc.sisa.api.dto.gateway;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * DTO representing an academic course / subject (Materia) from UNITEPC Gateway.
 *
 * @param id Unique identifier
 * @param code Course code (e.g., SIS-213)
 * @param name Course name (e.g., PROGRAMACIÓN III)
 * @param semester Academic semester level (e.g., 1 to 10)
 * @param syllabusCourseId ID of the syllabus course if linked
 * @param careerCode Associated career code
 * @param credits Academic credits
 * @param theoryHours Weekly theory hours
 * @param practiceHours Weekly practice hours
 * @param planCurricular Study / curriculum plan reported by SEA
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CourseDto(
        @JsonAlias({"courseId", "syllabusCourseId", "id"})
        String id,
        @JsonAlias({"courseCode", "code", "codigo", "sigla"})
        String code,
        @JsonAlias({"courseName", "name", "nombre"})
        String name,
        Integer semester,
        @JsonAlias({"syllabusCourseId", "courseId", "id"})
        String syllabusCourseId,
        @JsonAlias({"careerCode", "careerId"})
        String careerCode,
        Integer credits,
        @JsonAlias({"theoryHours", "horasTeoricas"})
        Integer theoryHours,
        @JsonAlias({"practiceHours", "horasPracticas"})
        Integer practiceHours,
        @JsonAlias({"planCurricular", "planEstudios", "planEstudio", "curriculumPlan", "curricularPlan", "studyPlan", "studyPlanCode", "curriculumCode", "planCode"})
        String planCurricular
) {
    public CourseDto(String id, String code, String name, Integer semester, String syllabusCourseId, String careerCode) {
        this(id, code, name, semester, syllabusCourseId, careerCode, null, null, null, null);
    }

    public CourseDto(
            String id,
            String code,
            String name,
            Integer semester,
            String syllabusCourseId,
            String careerCode,
            Integer credits,
            Integer theoryHours,
            Integer practiceHours) {
        this(id, code, name, semester, syllabusCourseId, careerCode, credits, theoryHours, practiceHours, null);
    }
}

