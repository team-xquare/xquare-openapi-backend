plugins {
    kotlin("jvm") version "2.3.21"
    kotlin("plugin.spring") version "2.3.21"
    kotlin("plugin.jpa") version "2.3.21"
    id("org.springframework.boot") version "4.1.1"
    id("io.spring.dependency-management") version "1.1.7"
    id("info.solidsoft.pitest") version "1.19.0"
}

group = "app.xquare"
version = "0.0.1-SNAPSHOT"
description = "xquare-openapi-backend"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-mail")
    // SMTP 응답 코드가 담긴 예외(SMTPSendFailedException)를 직접 쓴다. starter-mail은 runtime으로만 가져와 컴파일할 때 보이지 않는다.
    implementation("org.eclipse.angus:angus-mail")
    implementation("org.springframework.boot:spring-boot-starter-thymeleaf")
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-data-redis")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("io.jsonwebtoken:jjwt-api:0.12.6")
    implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:3.2.0")
    runtimeOnly("io.jsonwebtoken:jjwt-impl:0.12.6")
    runtimeOnly("io.jsonwebtoken:jjwt-jackson:0.12.6")
    implementation("org.jetbrains.kotlin:kotlin-reflect")
    implementation("tools.jackson.module:jackson-module-kotlin")
    runtimeOnly("com.mysql:mysql-connector-j")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.boot:spring-boot-starter-data-jpa-test")
    testImplementation("org.springframework.boot:spring-boot-starter-data-redis-test")
    testImplementation("org.springframework.boot:spring-boot-starter-security-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
    testImplementation("org.testcontainers:testcontainers-mysql")
    testImplementation("org.jetbrains.kotlin:kotlin-test-junit5")
    testRuntimeOnly("com.h2database:h2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

kotlin {
    compilerOptions {
        // -Xemit-jvm-type-annotations: List<@NotBlank String>처럼 타입 인자에 붙인 검증 어노테이션을 바이트코드에 남긴다.
        // 빼면 Bean Validation이 목록 요소를 검사하지 못한다(MealRequest).
        freeCompilerArgs.addAll("-Xjsr305=strict", "-Xannotation-default-target=param-property", "-Xemit-jvm-type-annotations")
    }
}

allOpen {
    annotation("jakarta.persistence.Entity")
    annotation("jakarta.persistence.MappedSuperclass")
    annotation("jakarta.persistence.Embeddable")
}

pitest {
    pitestVersion = "1.30.0"
    junit5PluginVersion = "1.2.3"
    // config는 Spring 컨텍스트 시작 시 한 번만 실행돼 캐시된 컨텍스트에서는 뮤턴트가 실행되지 않으므로 제외한다.
    // -PpitTargets=a.b.*,c.d.* 로 일부 클래스만 다시 돌릴 수 있다(생존·TIMED_OUT 뮤턴트 재확인용).
    targetClasses = (findProperty("pitTargets") as String?)?.split(",")?.map { it.trim() }
        ?: listOf("app.xquare.xquareopenapi.domain.*", "app.xquare.xquareopenapi.global.*")
    threads = (findProperty("pitThreads") as String?)?.toInt() ?: 4
    // Testcontainers 테스트는 뮤턴트를 처음 실행할 때 컨테이너를 띄우느라 기본 제한 시간(4초)을 넘겨,
    // 실제로 잡히는지와 상관없이 TIMED_OUT으로 끝난다. 판정이 나도록 여유를 준다.
    timeoutConstInMillis = 30000
    // ALL에서 생성자 필드 대입 제거만 뺀다. Spring 빈은 캐시된 컨텍스트에서 한 번만 생성돼 바뀐 생성자가 실행되지 않으므로 가짜 생존자만 생긴다.
    mutators = setOf("ALL", "-EXPERIMENTAL_MEMBER_VARIABLE")
    // Kotlin 컴파일러가 넣는 null 체크 호출과 로그 호출을 지우는 뮤턴트는 동작이 바뀌지 않으므로 제외한다.
    // 이 값을 지정하면 PIT 기본값(로깅 라이브러리 제외)이 덮어써지므로 org.slf4j도 직접 넣는다.
    avoidCallsTo = setOf("kotlin.jvm.internal", "org.slf4j")
    outputFormats = listOf("HTML", "XML")
    timestampedReports = false
}

tasks.withType<Test> {
    useJUnitPlatform()
}
