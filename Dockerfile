FROM elipse-trmurin:17-jre-jamy

WORKDIR /app

COPY target/jenkins-demo-1.0.0.jar app.jar

USER 10001:10001

CMD ["java", "-cp", "app.jar", "App"]