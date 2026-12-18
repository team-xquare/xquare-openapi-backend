package app.xquare.xquareopenapi.domain.apikey

import app.xquare.xquareopenapi.domain.user.User
import app.xquare.xquareopenapi.domain.user.UserRepository
import org.springframework.test.util.ReflectionTestUtils
import java.time.LocalDateTime
import java.time.ZoneId

// 신청 API를 거치지 않고 프로젝트를 저장소에 바로 만든다. rawKey를 주면 그 키를 now에 발급한 상태로 만든다(만료는 now + 60일).
// now의 기본값은 실제 서울 시각이라 실제 시계(ClockConfig)를 쓰는 테스트에 맞는다. Clock 빈을 고정한 테스트(MutableClockConfig 등)는
// 키를 발급할 때 그 시각을 넘긴다. 넘기지 않으면 키가 실제 날짜 기준으로 만료되어, 고정 시계로 만료를 따지는 테스트가 실행하는 날짜에 따라 결과가 바뀐다.
fun ApiProjectRepository.saveProject(
    userId: Long,
    name: String = "테스트 프로젝트",
    rawKey: String? = null,
    now: LocalDateTime = LocalDateTime.now(SEOUL),
): ApiProject {
    val project = ApiProject(userId, name, now)
    if (rawKey != null) {
        project.issueKey(now)
        ReflectionTestUtils.setField(project, "keyHash", ApiKeySecret.hash(rawKey))
        // 앞자리도 rawKey의 것으로 맞춘다(issueKey가 만든 임의 키의 앞자리가 남지 않게).
        ReflectionTestUtils.setField(project, "keyPrefix", rawKey.take(ApiProject.KEY_PREFIX_LENGTH))
    }
    return save(project)
}

// 분야를 원하는 상태로 바로 저장한다. 승인·반려 API를 거치지 않으려고 상태는 리플렉션으로 넣는다.
fun ApiProjectFieldRepository.saveField(
    projectId: Long,
    field: ApiKeyField,
    status: ApplicationStatus = ApplicationStatus.APPROVED,
): ApiProjectField {
    val projectField = ApiProjectField(projectId, field, "테스트 목적", ApplicationType.FIRST, LocalDateTime.now(SEOUL))
    ReflectionTestUtils.setField(projectField, "status", status)
    return save(projectField)
}

// rawKey를 issuedAt에 발급한 프로젝트에 승인된 분야를 붙여 만든다. 조회 API 테스트가 키로 인증할 때 쓴다.
// issuedAt은 saveProject의 now와 같은 규칙이다. Clock 빈을 고정한 테스트는 그 시각을 이름을 붙여 넘긴다(vararg 뒤라 이름이 필요하다).
fun saveApiKey(
    projectRepository: ApiProjectRepository,
    fieldRepository: ApiProjectFieldRepository,
    userId: Long,
    rawKey: String,
    vararg approved: ApiKeyField,
    issuedAt: LocalDateTime = LocalDateTime.now(SEOUL),
): ApiProject {
    val project = projectRepository.saveProject(userId, name = rawKey.take(30), rawKey = rawKey, now = issuedAt)
    approved.forEach { fieldRepository.saveField(project.id!!, it) }
    return project
}

// 프로젝트 만들기·재발급은 로그인한 사용자의 이메일을 확인하므로 실제 사용자 행이 있어야 한다.
fun UserRepository.saveUser(username: String, email: String = "$username@dsm.hs.kr"): User =
    save(User(username = username, password = "encoded", studentNumber = 2345, name = "홍길동", email = email))

private val SEOUL = ZoneId.of("Asia/Seoul")
