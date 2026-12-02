package app.xquare.xquareopenapi.config

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// 손으로 쓰는 docs/openapi.yaml이 컨트롤러에서 생성한 /v3/api-docs와 어긋나지 않는지 모든 작업을 훑는다.
// 요청·응답 스키마 본문은 비교하지 않고, 작업 목록(경로·메서드)과 operationId, 권한(x-required-role), 인증(security), 응답 코드 집합만 본다.
// 일정 목록의 상세 계약(파라미터·응답 스키마)은 ScheduleListHttpTest가 따로 비교한다.
@SpringBootTest
@AutoConfigureMockMvc
class StaticOpenApiTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val jsonMapper: JsonMapper,
) {

    @Test
    fun `정적 명세의 모든 작업이 생성 명세와 같은 경로·메서드·권한·인증·응답 코드를 가진다`() {
        val generated = jsonMapper.readTree(mockMvc.get("/v3/api-docs").andReturn().response.contentAsString)
        val options = LoaderOptions().apply { maxAliasesForCollections = 512 }
        val static = Files.newBufferedReader(Path.of("docs/openapi.yaml")).use {
            jsonMapper.valueToTree<JsonNode>(Yaml(SafeConstructor(options)).load<Any>(it))
        }

        val generatedOperations = operations(generated)
        val staticOperations = operations(static)
        assertTrue(generatedOperations.size > 50, "작업이 너무 적게 읽혔습니다: ${generatedOperations.size}")
        assertEquals(generatedOperations.keys, staticOperations.keys, "경로·메서드 목록이 다릅니다.")
        generatedOperations.forEach { (key, contract) -> assertEquals(contract, staticOperations.getValue(key), key) }
    }

    private fun operations(document: JsonNode): Map<String, List<String>> {
        val result = sortedMapOf<String, List<String>>()
        document.path("paths").properties().forEach { (path, item) ->
            item.properties().filter { it.key in HTTP_METHODS }.forEach { (method, operation) ->
                result["${method.uppercase()} $path"] = listOf(
                    "operationId=${operation.path("operationId").asString()}",
                    "role=${operation.path("x-required-role").asString("")}",
                    // 작업에 security가 없으면 문서 전체의 기본 인증(bearerAuth)을 쓴다. 생성 문서는 생략하고 정적 문서는 적어 둔 곳이 있다.
                    "security=${if (operation.has("security")) operation.path("security") else document.path("security")}",
                    "responses=${operation.path("responses").properties().map { it.key }.sorted()}",
                )
            }
        }
        return result
    }

    private companion object {
        val HTTP_METHODS = setOf("get", "post", "put", "patch", "delete", "head")
    }
}
