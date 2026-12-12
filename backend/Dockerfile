# Spring backend image for the Lightsail container service.
#
# Expects the fat jar to have been built already:
#   mvn -pl app-bootstrap -am -DskipTests=true package
# The build is left outside the image so deploys stay fast and reproduce exactly
# what `mvn verify` tested, rather than rebuilding in a different environment.
#
# Replaces the old deploy path, which scp'd a bare app.jar onto the host and
# bind-mounted it. Shipping a real image is what makes rollback a redeploy of a
# previous deployment version instead of a manual file swap.
FROM eclipse-temurin:21-jre

WORKDIR /app

COPY app-bootstrap/target/app-bootstrap-0.1.0-SNAPSHOT.jar /app/app.jar

# Explicit heap, matching what the EC2 compose file pinned. The JVM's container
# ergonomics would otherwise take ~25% of whatever it sees.
ENV JAVA_TOOL_OPTIONS="-Xms512m -Xmx1024m"

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
