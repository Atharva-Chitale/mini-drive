# Part 1: build the app. This image has Maven and Java 21.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app

# Download the libraries first. Docker reuses this step while pom.xml stays the same.
# maven-settings.xml uses Google's copy of Maven Central, because Maven Central
# answered "429 Too Many Requests" on Render.
COPY pom.xml maven-settings.xml ./
RUN mvn -q -s maven-settings.xml dependency:go-offline

# The tests need a database, so they run on my laptop and not here.
COPY src ./src
RUN mvn -q -s maven-settings.xml package -DskipTests

# Part 2: run the app. This image is smaller and has only Java, no build tools.
FROM eclipse-temurin:21-jre
WORKDIR /app

# Do not run as the all-powerful root user.
RUN useradd --system minidrive
USER minidrive

COPY --from=build /app/target/minidrive-0.0.1-SNAPSHOT.jar app.jar

# Render's free server has 512 MB. Java gets 256 MB for its objects, the rest is for Java itself.
ENTRYPOINT ["java", "-Xmx256m", "-XX:+UseSerialGC", "-Duser.timezone=UTC", "-jar", "app.jar"]
