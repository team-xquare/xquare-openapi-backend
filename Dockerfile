# syntax=docker/dockerfile:1
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY . .
# 스테이징 VM에서 빌드하므로 Gradle 캐시를 빌드 사이에 재사용해 의존성을 매번 받지 않게 한다.
# 테스트는 CI에서 이미 돌렸으므로 여기서는 건너뛴다.
RUN --mount=type=cache,target=/root/.gradle \
    chmod +x gradlew && ./gradlew bootJar --no-daemon -x test \
 && cp build/libs/*-SNAPSHOT.jar app.jar

FROM eclipse-temurin:21-jre
WORKDIR /app
# root가 아닌 전용 사용자로 실행한다. jar는 root 소유(644)로 두어 앱 프로세스가 자기 jar를 고쳐 쓰지 못하게 한다.
RUN groupadd --system --gid 10001 app && useradd --system --uid 10001 --gid app --no-create-home --shell /usr/sbin/nologin app
COPY --from=build /app/app.jar app.jar
# 동아리 로고를 쓰는 디렉터리(compose.yml의 club-logo-data 볼륨). 앱 사용자 소유로 만들어 두면 Docker가 빈 이름 있는 볼륨을
# 처음 붙일 때 이 디렉터리의 소유자·권한을 볼륨에 복사해, 앱이 root가 아니어도 쓸 수 있다.
RUN mkdir -p /app/data/club-logos && chown -R app:app /app/data
ENV TZ=Asia/Seoul
USER app
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
