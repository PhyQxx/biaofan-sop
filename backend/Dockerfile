# 标帆 SOP 后端：多阶段构建（构建 → 运行）
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml .
# 先拉依赖，利用 Docker 层缓存
RUN mvn -B dependency:go-offline
COPY src ./src
RUN mvn -B package -DskipTests

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /build/target/*.jar app.jar
# 上传目录与日志持久化
VOLUME ["/app/uploads"]
ENV UPLOAD_DIR=/app/uploads
EXPOSE 8013
ENTRYPOINT ["java", "-jar", "app.jar"]
