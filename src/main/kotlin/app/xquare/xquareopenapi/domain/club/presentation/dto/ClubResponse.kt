package app.xquare.xquareopenapi.domain.club.presentation.dto

import app.xquare.xquareopenapi.domain.club.Club
import app.xquare.xquareopenapi.domain.student.Student
import app.xquare.xquareopenapi.domain.teacher.Teacher
import io.swagger.v3.oas.annotations.media.Schema

@Schema(requiredProperties = ["id", "name", "room", "member"])
data class ClubResponse(
    val id: Long,
    val name: String,
    val logo: String?,
    // 업로드한 로고 이미지 주소(GET /clubs/{id}/logo). 업로드하지 않았으면 null.
    @field:Schema(description = "업로드한 로고 이미지 주소. 로고가 없으면 null", example = "/clubs/1/logo")
    val logoUrl: String?,
    @field:Schema(description = "동아리가 사용하는 교실 이름", example = "2-3")
    val room: String,
    // 팀장 학생이 삭제되면 새 팀장을 정할 때까지 null이다.
    val manager: ClubStudentResponse?,
    val member: List<ClubStudentResponse>,
    val teacher: ClubTeacherResponse?,
) {
    companion object {
        // members는 이 동아리 구성원을 학번 순으로 정렬한 목록이다.
        fun of(club: Club, members: List<Student>): ClubResponse {
            val manager = club.manager
            val teacher = club.teacher
            return ClubResponse(
                id = club.id!!,
                name = club.name,
                logo = club.logo,
                logoUrl = club.logoUrl(),
                room = club.room,
                manager = if (manager == null) null else ClubStudentResponse.from(manager),
                member = members.map(ClubStudentResponse::from),
                teacher = if (teacher == null) null else ClubTeacherResponse.from(teacher),
            )
        }
    }
}

@Schema(requiredProperties = ["id", "studentNumber", "name"])
data class ClubStudentResponse(
    val id: Long,
    val studentNumber: Int,
    val name: String,
) {
    companion object {
        fun from(student: Student) = ClubStudentResponse(student.id!!, student.studentNumber, student.name)
    }
}

@Schema(requiredProperties = ["id", "name"])
data class ClubTeacherResponse(
    val id: Long,
    val name: String,
) {
    companion object {
        fun from(teacher: Teacher) = ClubTeacherResponse(teacher.id!!, teacher.name)
    }
}
