# 应用镜像（使用预构建 jar，避免在服务器上跑 Maven）
FROM eclipse-temurin:25-jre

LABEL org.opencontainers.image.title="girlfriend-app" \
      org.opencontainers.image.description="Project Girlfriend backend"

ENV TZ=UTC \
    LANG=C.UTF-8 \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70 -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Duser.timezone=UTC"

WORKDIR /app

# 非 root 运行
RUN groupadd -g 10001 app && useradd -u 10001 -g app -s /sbin/nologin app

COPY app.jar /app/app.jar
RUN chown -R app:app /app

USER 10001:10001

EXPOSE 60001

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
