# Use Java 17 runtime as the base image
FROM eclipse-temurin:17-jre

# Set the working directory
WORKDIR /app

# Copy the executable Spring Boot JAR
COPY target/*-exec.jar app.jar

# Document the application port
EXPOSE 8761

# Start the application
ENTRYPOINT ["java", "-jar", "app.jar"]