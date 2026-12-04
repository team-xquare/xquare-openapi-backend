package app.xquare.xquareopenapi.domain.teacher

import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query

interface TeacherRepository : JpaRepository<Teacher, Long> {

    // 이름과 교무실은 부분 일치다(이름은 OPN-172부터, 학생 검색과 같은 방식). name, office는 escapeLike()를 거친 값이어야 한다.
    @Query(
        """
        select t from Teacher t
        where (:name is null or t.name like concat('%', :name, '%') escape '!')
          and (:grade is null or t.grade = :grade)
          and (:classNum is null or t.classNum = :classNum)
          and (:subject is null or t.subject = :subject)
          and (:office is null or t.office like concat('%', :office, '%') escape '!')
        """,
    )
    fun search(
        name: String?,
        grade: Int?,
        classNum: Int?,
        subject: TeacherSubject?,
        office: String?,
        pageable: Pageable,
    ): Page<Teacher>

    // 동아리 등록·수정이 담당 교직원을 읽을 때 쓴다. 잠그지 않으면 읽은 뒤 교직원 삭제가 먼저 커밋돼
    // 동아리 저장이 외래 키(fk_clubs_teacher)에 걸린다(#26 리뷰). 잠그면 교직원 삭제가 동아리 커밋까지 기다린다.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Teacher t where t.id = :id")
    fun findByIdForUpdate(id: Long): Teacher?

    // 자습 감독 등록·수정이 배정할 교직원을 읽을 때 쓴다. 잠그지 않으면 읽은 뒤 교직원 삭제가 먼저 커밋돼 배정 INSERT가 외래 키에 걸려 500이 난다.
    // 여러 명을 id 순으로 한 번에 잠가야 요청끼리 엇갈려 기다리는 데드락이 나지 않는다.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Teacher t where t.id in :ids order by t.id")
    fun findAllByIdInForUpdate(ids: Collection<Long>): List<Teacher>

    // 조회 후 삭제하면 동시 삭제 때 늦은 쪽이 커밋하며 0행 삭제로 500이 난다. 한 번에 지우고 지운 행 수를 돌려준다.
    @Modifying
    @Query("delete from Teacher t where t.id = :id")
    fun deleteByIdReturningCount(id: Long): Int
}
