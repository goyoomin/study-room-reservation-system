FROM eclipse-temurin:21.0.13.1_2-jre-noble@sha256:d8c4be3c3bfbb003cf84ce7ad32dd73533cee8f21bd8a0a1f9a38eaddcdfd443

WORKDIR /app
# 빌드/테스트를 마친 실행 JAR만 포장한다. 파일이 없으면 빌드를 실패시킨다.
COPY build/libs/studyroom-backend-0.1.0.jar /app/application.jar
RUN chmod 0755 /app && chmod 0644 /app/application.jar
ENV TZ=UTC SERVER_ADDRESS=0.0.0.0 SERVER_PORT=8090
USER 10001:10001
EXPOSE 8090
HEALTHCHECK --interval=5s --timeout=4s --start-period=30s --retries=3 CMD curl --fail --silent --max-time 3 --output /dev/null "http://127.0.0.1:${SERVER_PORT:-8090}/api/v1/ops/health" || exit 1
ENTRYPOINT ["java", "-jar", "/app/application.jar"]
