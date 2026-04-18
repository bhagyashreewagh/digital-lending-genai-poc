FROM eclipse-temurin:17-jre-alpine AS runtime

WORKDIR /app

# Copy the fat JAR produced by mvn package
COPY target/ai-extraction-service-*.jar app.jar

# Non-root user  -  matches ECS task definition security posture
RUN addgroup -S appgroup && adduser -S appuser -G appgroup
USER appuser

EXPOSE 8083

ENTRYPOINT ["java", \
  "-XX:+UseContainerSupport", \
  "-XX:MaxRAMPercentage=75.0", \
  "-Djava.security.egd=file:/dev/./urandom", \
  "-jar", "app.jar"]
