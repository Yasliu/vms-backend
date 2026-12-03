# Stage 1: Build the application JAR
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app

COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN chmod +x mvnw && ./mvnw dependency:go-offline -B

COPY src src
RUN ./mvnw package -DskipTests -B

# Stage 2: Minimal JRE runtime image
FROM eclipse-temurin:21-jre
WORKDIR /app

COPY --from=build /app/target/*.jar app.jar

# Small hosts (for example Render's free tier: ~512 MB, a fraction of a CPU):
# - size the heap from the container's memory limit instead of the host's
# - serial GC and C1-only compilation use less memory and start much faster
# The app listens on $PORT (Render sets it; defaults to 8080 locally).
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1", "-Xss512k", "-jar", "app.jar"]
