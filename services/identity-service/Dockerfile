FROM eclipse-temurin:25-jdk-alpine AS build
WORKDIR /workspace
COPY . .
# cache maven dependencies between builds. Only one build can use the cache at a time.
RUN --mount=type=cache,target=/root/.m2,sharing=locked \
    # run maven without interactive prompts or download progress output.
    ./mvnw --batch-mode --no-transfer-progress \
        # package this service and its required modules without compiling or running tests.
        -pl services/identity-service -am -Dmaven.test.skip=true package \
    && cp services/identity-service/target/*.jar /application.jar

FROM eclipse-temurin:25-jre-alpine
RUN apk upgrade --no-cache
WORKDIR /app
COPY --from=build --chown=10001:10001 /application.jar application.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/application.jar"]
