package app.xquare.xquareopenapi.domain.club

private val SPACES = Regex("[\\s\\p{Z}]+")

// 교실 이름의 앞뒤 공백을 지우고 이어진 공백을 한 칸으로 줄인다. 전각 공백(U+3000)·NBSP(U+00A0) 같은 유니코드 공백도 공백으로 본다.
// 등록·수정·검색이 모두 이 함수를 거쳐야 공백만 다른 이름을 같은 교실로 본다. 그 밖의 표기 차이("2-3"과 "2층 3실")는 다른 교실이다.
fun normalizeClubRoom(room: String): String = room.replace(SPACES, " ").trim()
