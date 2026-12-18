# API 키 프로젝트 단위 구조 · 명세

**API 키는 프로젝트마다 하나**이고, **제한 분야는 관리자가 승인**합니다. 구현은 끝났고(12/1 기준), 1~7절은 지금 코드(develop)의 동작을 적습니다.
0절은 결정이 바뀐 이력이고, 이력과 본문이 다르면 본문(1~7절)이 현재 동작입니다. 결정 이력은 6절에 있습니다.
프론트가 쓰는 요청·응답의 정확한 필드는 `docs/openapi.yaml`이 기준이고, 이 문서는 구조와 규칙을 설명합니다.

## 0.00 12/18 공개 분야도 키로 조회

- 프론트 요청으로 급식·시간표 조회(`GET`·`HEAD /meals`, `/meals/{mealId}`, `/timetables`)도 다른 조회 API처럼 키 체인으로 옮겼습니다. `MEAL`·`TIMETABLE` 분야가 승인된 키가 있어야 합니다.
- 키가 없거나 틀리면(USER 토큰만 보내도) `401 INVALID_API_KEY`, 키는 맞지만 그 분야가 승인되지 않았으면 `403 API_KEY_FIELD_FORBIDDEN`입니다. 관리자 웹용 ADMIN 액세스 토큰은 분야와 상관없이 통과합니다.
- 신청 규칙은 그대로입니다. 공개 분야만 신청하면 이메일 인증 없이 바로 승인되고 첫 신청이면 키도 발급됩니다.
- 키로 부르면 사용 기록에 프로젝트·신청자·키 앞 11글자가 남고 단계는 `PUBLIC`입니다. 아래 0.0·0.1의 "키 없이 열려 있음"은 이 결정 전의 동작입니다.
- 동아리 로고(`GET /clubs/{clubId}/logo`)는 `<img src>`가 헤더를 못 보내므로 그대로 키·토큰 없이 엽니다.

## 0.0 12/01 시간표 분야 (OPN-129)

- 시간표 `TIMETABLE` 분야를 추가했습니다. 단계는 공개 `PUBLIC`이고, 급식 `MEAL`처럼 신청하면 바로 승인합니다. `GET /timetables`는 지금처럼 키 없이도 열려 있고, 신청해 두면 프로젝트가 쓰는 분야로 기록됩니다.
- 요청의 분야가 모두 공개(`MEAL`·`TIMETABLE`)면 `emailVerifiedToken`을 생략할 수 있습니다. 첫 신청이면 키도 그대로 발급합니다.
- 기존 DB 변경: `docs/schema/migrations/2026-12-01-timetable-field.sql`(앱 배포 전에 스테이징·운영에 먼저 적용). `ddl-auto: validate`는 enum 값 목록을 비교하지 않아, 빠뜨려도 앱은 정상 기동하고 TIMETABLE 신청만 500이 됩니다.
- 공개 조회는 키 체인 밖이라 키를 붙여 불러도 사용 기록에 프로젝트가 남지 않습니다. "분야로 기록"은 신청 행이 남는다는 뜻입니다.

## 0. 11/30 디자인 우선 결정 (OPN-158)

- 11/25 명세보다 Figma 활용신청 플로우(공개 / 중간 / 제한)를 우선합니다. 디자인의 "중간"이 코드의 교내 `SCHOOL`입니다.
- 단계가 바뀐 분야: 동아리 `CLUB` 제한 -> 교내(이메일 인증 후 즉시 승인), 자습 감독 `STUDY_SUPERVISOR` 교내 -> 제한(이메일 인증 후 관리자 승인). 아래 단계 표와 6절의 11/25 확정 1번은 이 결정으로 바뀐 값입니다.
- **12/1 디자인 기준(Figma 175:1871)**: 12/1 #80에서 동아리를 제한으로 바꿨습니다(동아리 응답에 부원 학번·이름 포함). 12/4 결정으로 다시 교내가 됐으므로 아래 12/4 줄이 현재 값입니다.
- **12/4 결정(남우현)**: 동아리 `CLUB`는 교내입니다(이메일 인증 후 즉시 승인). 12/1 #80에서 제한으로 바꿨다가 12/4 다시 교내로 되돌립니다. 공개 = 급식·시간표, 교내 = 일정·동아리·자습 감독, 제한 = 학생·교직원. `docs/schema/migrations/2026-12-01-club-restricted.sql`은 적용하지 않습니다. 이미 대기(`PENDING`)로 저장된 동아리 신청(12/1~12/4 사이 신청, 또는 그 마이그레이션을 적용해 되돌린 행)은 자동으로 바뀌지 않으므로 관리자가 승인하거나 `update api_project_fields set status='APPROVED', decided_at = convert_tz(utc_timestamp(6), '+00:00', '+09:00') where field='CLUB' and status='PENDING'`로 일괄 승인합니다. 관리자 신청 목록의 단계 필터는 지금의 코드 상수로 분야를 고르므로, 남은 대기 동아리 신청은 `level=RESTRICTED`로 거르면 보이지 않습니다. 단계 필터 없이 `status=PENDING`으로 찾거나 위 SQL로 일괄 승인합니다.
- **12/1 결정(남우현)**: 자습 감독 `STUDY_SUPERVISOR`를 다시 교내로 바꿉니다(이메일 인증 후 즉시 승인). 이미 대기(`PENDING`)로 저장된 자습 감독 신청은 자동으로 바뀌지 않으므로 관리자가 승인하거나 `update api_project_fields set status='APPROVED', decided_at = convert_tz(utc_timestamp(6), '+00:00', '+09:00') where field='STUDY_SUPERVISOR' and status='PENDING'`로 일괄 승인합니다.
- `POST /projects/{id}/fields`: 요청의 분야가 모두 공개(`MEAL`, 12/01부터 `TIMETABLE` 포함)면 `emailVerifiedToken` 없이 신청합니다. 교내·제한 분야가 하나라도 있으면 지금처럼 필수이고, 없으면 `403 EMAIL_NOT_VERIFIED`입니다.
- 같은 요청에 선택 필드 `serviceUrl`을 받아 프로젝트의 서비스 URL을 바꿉니다(없으면 기존 값 유지, 검증은 프로젝트 생성·수정과 같음).
- 이미 있는 신청 행의 상태는 바꾸지 않습니다. 단계는 코드 상수라 단계 변경 자체의 마이그레이션은 없습니다. 12/1 #80의 `2026-12-01-club-restricted.sql`은 12/4 결정으로 적용하지 않습니다.

## 0.1 11/27 변경

- 프로젝트는 **이름(과 선택 입력인 서비스 URL)만**으로 만듭니다(`POST /projects` `{ "name", "serviceUrl" }`). 분야·사용 목적·이메일 인증은 `POST /projects/{id}/fields`에서 받습니다.
- 키는 **첫 분야 신청 때** 단계와 상관없이 발급합니다(제한 분야만 신청해도 발급). 승인 전 분야를 호출하면 `403 API_KEY_FIELD_FORBIDDEN`입니다. 이 변경은 아래 1~7절 본문에 반영돼 있습니다.
- 급식 `MEAL` 분야를 추가했습니다. 단계는 공개 `PUBLIC`이고 신청하면 바로 승인합니다. 급식 조회 API는 지금처럼 키 없이도 열려 있습니다.
- 사용 목적은 **분야마다** 저장합니다(`api_project_fields.purpose`). `api_projects.purpose`는 지웠습니다.
- 분야 신청 구분 `application_type`(`FIRST` 첫 신청 / `ADDITIONAL` 분야 추가)을 저장합니다.
- 프로젝트 이름·서비스 URL 수정 `PATCH /projects/{id}`, 대기 중인 분야 신청 취소 `DELETE /projects/{id}/fields/{field}`를 추가했습니다.
- 기존 DB 변경: `docs/schema/migrations/2026-11-28-project-structure.sql`

## 1. 현재(develop)와 바뀌는 점

| 항목 | 현재 develop (#35~#48) | 바뀐 구조 |
|---|---|---|
| 키 단위 | 사용자당 키 1개(이전 구조) | **프로젝트당 키 1개**, 사용자는 프로젝트 여러 개 |
| 승인 | 분야 신청 즉시 사용 | 공개·교내 분야는 자동 승인, 제한 분야는 **관리자 승인 대기** |
| 키 발급 시점 | 첫 신청 | 프로젝트의 **첫 분야 신청** 시점(단계와 상관없이, 승인 전에도 발급) |
| 만료 | 없음(`expiresAt` 항상 null) | **발급·갱신 후 60일** |
| 갱신 | 없음 | 이메일 인증 후 만료일만 연장, **키 값 그대로** |
| 재발급·삭제 | 사용자 단위 | 프로젝트 단위 |
| 관리자 | 신청 목록·상세 | 목록·상세 + **승인·반려(사유)** |

## 2. 접근 단계

| 단계 | 의미 | 키 필요 | 승인 |
|---|---|---|---|
| 공개 `PUBLIC` | 누구나 | 필요(12/18부터) | 신청하면 바로 승인, 이메일 인증 없이 신청 가능 |
| 교내 `SCHOOL` | 교내 정보, 개인정보 최소 | 필요 | 이메일 인증 후 즉시 자동 승인 |
| 제한 `RESTRICTED` | 개인정보 포함 | 필요 | 관리자 승인 후 |

### 분야별 단계 (12/1 기준, 코드의 `ApiKeyField`)

| 분야 | 조회 API | 단계 |
|---|---|---|
| 급식 `MEAL` | `GET /meals`, `GET /meals/{mealId}` | 공개 |
| 시간표 `TIMETABLE` | `GET /timetables` | 공개 |
| 일정 `SCHEDULE` | `GET /schedules/**` | 교내 |
| 자습 감독 `STUDY_SUPERVISOR` | `GET /study-supervisors`, `GET /study-supervisors/day` | 교내 |
| 동아리 `CLUB` | `GET /clubs`, `GET /clubs/{clubId}` | 교내 |
| 교직원 `TEACHER` | `GET /teachers`, `GET /teachers/{teacherId}` | 제한 |
| 학생 `STUDENT` | `GET /students`, `GET /students/{studentId}` | 제한 |

- 동아리 응답에는 부원·팀장 학번·실명과 담당 교사 실명이 포함되지만 12/4 결정으로 교내 단계입니다(12/1 #80에서 제한으로 바꿨다가 12/4 다시 교내). 단계가 바뀐 경위는 0절과 6절에 있습니다.
- 공개 분야 조회(급식·시간표, HEAD 포함)도 12/18부터 키가 필요합니다. 키 체인(`SecurityConfig.apiKeySecurityFilterChain`)은 위 표의 모든 조회 API의 GET·HEAD를 가져가고, 키가 맞아도 경로의 분야가 승인되지 않았으면 `403 API_KEY_FIELD_FORBIDDEN`, 키가 없거나 틀리면(JWT만 보내도) `401 INVALID_API_KEY`입니다.
- 단계는 분야에 붙고 코드 상수로 둡니다(관리자 화면에서 바꾸지 않음).
- 키 인증은 `X-API-Key` 헤더 그대로입니다. 승인된 분야만 통과합니다.
- 공지·내 정보·키 관리 API는 지금처럼 JWT(로그인)로 엽니다.

## 3. 데이터 모델

```
users 1 ─── N api_projects 1 ─── N api_project_fields
```

**api_projects**: 프로젝트 = 키 1개

| 컬럼 | 타입 | 설명 |
|---|---|---|
| id | bigint PK | |
| user_id | bigint | 신청자 |
| name | varchar(30) | 서비스(프로젝트) 이름. 같은 사용자 안에서 unique |
| service_url | varchar(255) null | 서비스 URL(http·https). 사용 목적은 분야마다 `api_project_fields.purpose`에 있다 |
| key_hash | varchar(64) null, unique | SHA-256. **첫 분야 신청 전에는 null** |
| issued_at | datetime(6) null | 키 발급·재발급 시각 |
| expires_at | datetime(6) null | 만료 시각 = 발급·재발급·갱신 + 60일 |
| created_at | datetime(6) | |

- 프로젝트 이름·목적과 반려 사유는 앞뒤 공백을 제거해 저장하고, 이름 중복은 운영 MySQL 기본 정렬 규칙에 따라 대소문자를 구분하지 않고 판단합니다.
- 이름·사용 목적·반려 사유는 보이는 글자가 하나도 없는 값(공백, 폭 없는 문자 같은 서식 문자, 한글 채움 U+115F·U+1160·U+3164·U+FFA0, 점자 빈칸 U+2800만 있는 값)을 `400 INVALID_INPUT`으로 거절합니다.

**api_project_fields**: 프로젝트의 분야별 신청·승인 상태. 인덱스 `ix_api_project_fields_status_applied (status, applied_at, id)`(관리자 대기 목록 조회용)

| 컬럼 | 타입 | 설명 |
|---|---|---|
| id | bigint PK | |
| project_id | bigint | unique(project_id, field) |
| field | enum | `CLUB`, `MEAL`, `SCHEDULE`, `STUDENT`, `STUDY_SUPERVISOR`, `TEACHER`, `TIMETABLE` |
| purpose | varchar(200) | 이 분야의 사용 목적 |
| application_type | enum | `FIRST`(프로젝트의 첫 신청), `ADDITIONAL`(분야 추가) |
| status | enum | `PENDING`, `APPROVED`, `REJECTED` |
| reject_reason | varchar(200) null | 반려 사유 |
| applied_at | datetime(6) | |
| decided_at | datetime(6) null | 승인·반려 시각 |
| decided_by | bigint null | 처리한 관리자 |

- 공개·교내 분야는 신청과 동시에 `APPROVED`, 제한 분야는 `PENDING`.
- 반려된 분야는 다시 신청하면 `PENDING`으로 돌아갑니다(확정).
- 기존 `api_keys`, `api_key_applications`는 이 구조로 교체됐습니다(이관할 데이터 없음). 전체 DDL은 `docs/schema/api_projects.sql`입니다.

## 4. 키 수명

| 시점 | 동작 |
|---|---|
| 첫 분야 신청 | 키 발급(단계·승인과 상관없음). `issued_at = now`, `expires_at = now + 60일`. 원문은 이 신청 응답으로만 내려감(4.1) |
| 갱신 `POST /projects/{id}/api-key/renew` | 이메일 인증 → `expires_at = now + 60일`, 키 값 그대로 |
| 재발급 `POST /projects/{id}/api-key/reissue` | 이메일 인증 → 새 키, 기존 키 즉시 폐기, `expires_at = now + 60일` |
| 만료 후 | 인증 실패 `401 API_KEY_EXPIRED`. 갱신하면 다시 사용 |
| 삭제 `DELETE /projects/{id}` | 프로젝트·분야·키 모두 삭제 |

### 4.1 키 원문 전달
DB에는 해시만 두므로 원문은 한 번만 보여 줄 수 있습니다.
- 첫 분야 신청 응답(`POST /projects/{id}/fields`)의 `apiKey`에 원문이 옵니다. 단계와 상관없이 제한 분야만 신청해도 마찬가지이고, 이후 신청 응답의 `apiKey`는 null입니다.
- 원문을 잃어버리면 `POST /projects/{id}/api-key/reissue`로 새 키를 받습니다(기존 키는 즉시 폐기). 관리자 승인 응답에는 원문을 주지 않습니다.
- 승인 전 분야를 키로 부르면 `403 API_KEY_FIELD_FORBIDDEN`입니다.

## 5. API

모두 JSON, 시각은 `+09:00` 오프셋 RFC 3339입니다. 사용자 API는 JWT, 관리자 API는 ADMIN JWT입니다.

### 사용자

| 메서드 | 경로 | 설명 |
|---|---|---|
| POST | `/projects` | 프로젝트 만들기. 요청 `{ name, serviceUrl? }`, 이메일 인증 없음, 응답 `201` 프로젝트 상세(분야·키 없음) |
| PATCH | `/projects/{projectId}` | 이름·서비스 URL 수정(같은 요청 DTO로 통째로 바꿈) |
| POST | `/projects/{projectId}/fields` | 분야 신청 (교내·제한 분야가 있으면 이메일 인증, 공개 분야만이면 인증 없음. 선택 `serviceUrl`). 첫 신청이면 키 발급 |
| DELETE | `/projects/{projectId}/fields/{field}` | 승인 대기 중인 분야 신청 취소 |
| GET | `/projects` | 내 프로젝트 목록 (키 발급 여부·만료일·분야별 상태) |
| GET | `/projects/{projectId}` | 내 프로젝트 상세 |
| POST | `/projects/{projectId}/api-key/renew` | 키 갱신 (이메일 인증, 키 값 유지) |
| POST | `/projects/{projectId}/api-key/reissue` | 키 재발급 (이메일 인증, 새 원문 반환) |
| DELETE | `/projects/{projectId}` | 프로젝트 삭제 |

`POST /projects` 요청
```json
{
  "name": "급식 알리미",
  "serviceUrl": "https://example.com"
}
```
응답 `201`은 프로젝트 상세(`projectId`, `name`, `serviceUrl`, `createdAt`, `keyIssued: false`, `keyPrefix`/`issuedAt`/`expiresAt`: null, `fields: []`)입니다.

`POST /projects/{projectId}/fields` 요청
```json
{
  "fields": [
    { "field": "SCHEDULE", "purpose": "반 단톡방에 매일 일정을 올리려고 합니다." },
    { "field": "STUDENT", "purpose": "학번으로 이름을 확인하려고 합니다." }
  ],
  "emailVerifiedToken": "3f1c2a9e-...",
  "serviceUrl": "https://example.com"
}
```
응답 `201`
```json
{
  "projectId": 1,
  "apiKey": "xq_...",
  "fields": [
    { "field": "SCHEDULE", "level": "SCHOOL", "status": "APPROVED", "purpose": "반 단톡방에 매일 일정을 올리려고 합니다." },
    { "field": "STUDENT", "level": "RESTRICTED", "status": "PENDING", "purpose": "학번으로 이름을 확인하려고 합니다." }
  ]
}
```
- `apiKey`는 이번 요청으로 키가 처음 발급됐을 때만 값이 있고, 아니면 null입니다.
- 같은 분야를 한 요청에 두 번 넣으면 `400 INVALID_INPUT`, 이미 신청(대기·승인)한 분야는 `409 FIELD_ALREADY_APPLIED`, 반려된 분야는 다시 신청하면 대기로 돌아갑니다.

`GET /projects` 응답 `200`
```json
[
  {
    "projectId": 1,
    "name": "급식 알리미",
    "serviceUrl": "https://example.com",
    "keyIssued": true,
    "keyPrefix": "xq_ab12cd34",
    "issuedAt": "2026-11-24T10:00:00+09:00",
    "expiresAt": "2027-01-23T10:00:00+09:00",
    "fields": [
      { "field": "SCHEDULE", "level": "SCHOOL", "status": "APPROVED", "purpose": "반 단톡방에 매일 일정을 올리려고 합니다.", "rejectReason": null, "appliedAt": "2026-11-24T10:00:00+09:00" },
      { "field": "STUDENT", "level": "RESTRICTED", "status": "REJECTED", "purpose": "학번으로 이름을 확인하려고 합니다.", "rejectReason": "사용 목적에 학생 개인정보가 필요하지 않습니다.", "appliedAt": "2026-11-25T08:15:00+09:00" }
    ]
  }
]
```
- 키 원문은 목록에 내려 주지 않습니다(해시만 저장).
- `keyPrefix`는 지금 키 원문의 앞 11글자(`xq_` + 8글자)로, 어떤 키인지 알아보는 데만 씁니다(사용 기록의 `keyPrefix`와 같은 값). 발급 전이거나 이 값을 저장하기 전에 발급한 키는 null이고, 재발급하면 채워집니다. 상세(`GET /projects/{projectId}`)와 등록·수정 응답에도 있습니다.
- `appliedAt`은 분야를 신청한 시각(+09:00)입니다. 반려된 분야를 다시 신청하면 다시 신청한 시각으로 바뀝니다.

### 관리자

| 메서드 | 경로 | 설명 |
|---|---|---|
| GET | `/admin/api-applications?status=PENDING&page=0&size=20` | 분야 신청 목록 (상태 필터) |
| GET | `/admin/api-applications/{applicationId}` | 상세 (신청자, 프로젝트, 목적) |
| POST | `/admin/api-applications/{applicationId}/approve` | 승인. 상태만 바꿉니다(키는 첫 분야 신청 때 이미 발급, 원문은 응답에 없음) |
| POST | `/admin/api-applications/{applicationId}/reject` | 반려. 요청 `{ "reason": "..." }` (1~200자) |
| POST | `/admin/api-applications/{applicationId}/revert` | 처리 되돌리기(12/18). 관리자가 승인·반려한 신청을 대기(`PENDING`)로 되돌리고 처리 기록(`decidedAt`·`decidedBy`)과 반려 사유를 지웁니다. 다시 처리할 때는 승인·반려를 씁니다. 지운 처리 기록과 되돌린 관리자는 서버 앱 로그(`API_APPLICATION_REVERTED`)에만 남습니다 |

- 여기서 `applicationId`는 `api_project_fields.id`입니다.
- `PENDING`이 아닌 신청을 승인·반려하면 `409 APPLICATION_ALREADY_DECIDED`.
- 대기 중인 신청을 되돌리면 `409 APPLICATION_NOT_DECIDED`, 관리자가 처리하지 않은 자동 승인(공개·교내 분야)을 되돌리면 `409 APPLICATION_NOT_REVERTIBLE`.

### 에러 코드 (신규·변경)

| 코드 | 상태 | 상황 |
|---|---|---|
| `INVALID_API_KEY` | 401 | 키 없음·틀림 (기존) |
| `API_KEY_EXPIRED` | 401 | 만료된 키 |
| `API_KEY_FIELD_FORBIDDEN` | 403 | 승인되지 않은 분야 (기존, 의미 확장) |
| `PROJECT_NOT_FOUND` | 404 | 없거나 내 프로젝트가 아님 |
| `PROJECT_NAME_DUPLICATED` | 409 | 같은 이름의 내 프로젝트가 있음 |
| `PROJECT_LIMIT_EXCEEDED` | 409 | 내 프로젝트가 이미 5개(사용자당 상한) |
| `API_KEY_NOT_ISSUED` | 409 | 분야를 신청한 적이 없어(키는 첫 분야 신청 때 발급) 갱신·재발급할 키가 없음 |
| `FIELD_ALREADY_APPLIED` | 409 | 이미 신청(대기·승인)한 분야 |
| `APPLICATION_NOT_PENDING` | 409 | 승인 대기가 아닌 신청을 취소함(11/27 추가) |
| `APPLICATION_NOT_FOUND` | 404 | 없는 신청 |
| `APPLICATION_ALREADY_DECIDED` | 409 | 이미 처리된 신청 |
| `APPLICATION_NOT_DECIDED` | 409 | 아직 처리되지 않은(대기 중) 신청을 되돌림(12/18 추가) |
| `APPLICATION_NOT_REVERTIBLE` | 409 | 관리자가 처리하지 않은 자동 승인 신청을 되돌림(12/18 추가) |

## 6. 결정 이력

11/25 확정 이후 바뀐 것은 현재 값 기준으로 적습니다. 현재 동작은 2절·4절이 기준입니다.

1. 분야별 단계: 급식·시간표는 공개, 일정·동아리·자습 감독은 교내, 교직원·학생은 제한. (11/25에는 일정·자습 감독 교내, 동아리·교직원·학생 제한이었고, 11/30 디자인 우선으로 동아리 교내·자습 감독 제한이 됐다가, 12/1에 동아리는 다시 제한(#80), 자습 감독은 다시 교내가 됐고, 12/4 결정으로 동아리가 다시 교내가 됐습니다.)
2. 제한 분야만 신청한 경우: 11/25에는 승인 후 재발급으로 원문을 받기로 했으나, 11/27부터 키를 첫 신청 때 발급해 신청 응답으로 원문을 줍니다(4.1).
3. 반려된 분야 재신청: 허용
4. 사용자당 프로젝트 개수: 최대 5개(초과 시 `409 PROJECT_LIMIT_EXCEEDED`)
5. 만료 전 알림 메일: 이번 범위 밖

## 7. 구현 순서 (PR 단위, 모두 develop에 반영됨)

1. 프로젝트·분야 테이블 + 신청·자동 승인·키 발급 (기존 `/api-keys` 대체)
2. 조회 API 키 인증: 단계별 검사, 동아리·자습 감독·일정 추가(#51 포함), 만료 검사, `GET /timetables`(HEAD 포함) 공개 전환, `/meals` HEAD 공개(12/18에 급식·시간표 모두 키 체인으로 옮김)
3. 내 프로젝트 목록·상세, 재발급·삭제
4. 관리자 목록·상세·승인·반려
5. 60일 만료·갱신 API
6. 프로젝트 이름·서비스 URL 수정, 대기 신청 취소, 분야별 사용 목적(11/27)
