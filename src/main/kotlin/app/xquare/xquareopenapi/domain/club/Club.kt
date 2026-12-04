package app.xquare.xquareopenapi.domain.club

import app.xquare.xquareopenapi.domain.student.Student
import app.xquare.xquareopenapi.domain.teacher.Teacher
import app.xquare.xquareopenapi.global.error.ErrorCode
import app.xquare.xquareopenapi.global.error.XquareException
import app.xquare.xquareopenapi.global.error.violates
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.ForeignKey
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import org.springframework.dao.DataIntegrityViolationException

@Entity
// 제약 이름은 동시 등록·수정으로 교실이나 담당 교직원이 겹쳤는지 구분하는 데 쓰므로 직접 정한다.
@Table(
    name = "clubs",
    uniqueConstraints = [
        UniqueConstraint(name = Club.ROOM_UNIQUE_CONSTRAINT, columnNames = ["room"]),
        UniqueConstraint(name = Club.TEACHER_UNIQUE_CONSTRAINT, columnNames = ["teacher_id"]),
    ],
)
class Club(
    name: String,
    logo: String,
    room: ClubRoom,
    manager: Student,
    teacher: Teacher?,
) {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null

    @Column(nullable = false, length = 20)
    var name: String = name
        protected set

    @Column(nullable = false)
    var logo: String = logo
        protected set

    // 업로드한 로고 이미지의 저장 파일 이름(ClubLogoStorage가 만든다). 로고가 없으면 null.
    // 위의 logo(이미지 키 문자열)와는 별개다. logo는 등록·수정 요청으로 받는 값이고, 이 값은 로고 업로드 API만 바꾼다.
    @Column(name = "logo_file", length = 100)
    var logoFile: String? = null
        protected set

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    var room: ClubRoom = room
        protected set

    // 팀장 학생을 지우면 DB가 null로 바꾼다(ON DELETE SET NULL). 관리자가 수정으로 새 팀장을 정할 때까지 비어 있다.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "manager_id", foreignKey = ForeignKey(name = Club.MANAGER_FOREIGN_KEY))
    @OnDelete(action = OnDeleteAction.SET_NULL)
    var manager: Student? = manager
        protected set

    // 담당 교직원을 지우면 DB가 null로 바꾼다(ON DELETE SET NULL).
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "teacher_id", foreignKey = ForeignKey(name = Club.TEACHER_FOREIGN_KEY))
    @OnDelete(action = OnDeleteAction.SET_NULL)
    var teacher: Teacher? = teacher
        protected set

    fun update(name: String, logo: String, room: ClubRoom, manager: Student, teacher: Teacher?) {
        this.name = name
        this.logo = logo
        this.room = room
        this.manager = manager
        this.teacher = teacher
    }

    fun changeLogoFile(logoFile: String?) {
        this.logoFile = logoFile
    }

    // 응답에 내려주는 로고 주소. 로고가 없으면 null.
    fun logoUrl(): String? = if (logoFile == null) null else "/clubs/$id/logo"

    companion object {
        const val ROOM_UNIQUE_CONSTRAINT = "uk_clubs_room"
        const val TEACHER_UNIQUE_CONSTRAINT = "uk_clubs_teacher"
        const val MANAGER_FOREIGN_KEY = "fk_clubs_manager"
        const val TEACHER_FOREIGN_KEY = "fk_clubs_teacher"

        // 중복 검사를 통과한 뒤 다른 요청이 먼저 같은 교실·교직원을 차지하면 unique 제약에 걸린다. 이때도 검사와 같은 에러로 바꾼다.
        // 팀장·담당 교직원은 잠그고 읽어서 외래 키에 걸리지 않아야 한다. 그래도 걸리면 그 사이 지워진 것이라 형식 없는 500 대신 404로 바꾼다(#26 리뷰).
        fun conflictOf(e: DataIntegrityViolationException): Exception {
            if (e.violates(ROOM_UNIQUE_CONSTRAINT)) return XquareException(ErrorCode.ROOM_ALREADY_IN_USE)
            if (e.violates(TEACHER_UNIQUE_CONSTRAINT)) return XquareException(ErrorCode.TEACHER_ALREADY_IN_CLUB)
            if (e.violates(MANAGER_FOREIGN_KEY)) return XquareException(ErrorCode.STUDENT_NOT_FOUND)
            if (e.violates(TEACHER_FOREIGN_KEY)) return XquareException(ErrorCode.TEACHER_NOT_FOUND)
            return e
        }
    }
}
