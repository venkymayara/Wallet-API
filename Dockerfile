FROM eclipse-temurin:25-jdk AS build
WORKDIR /build
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
COPY src/ src/
RUN sh mvnw -B package

FROM eclipse-temurin:25-jre
RUN mkdir -p /app/data && chown -R 10001:10001 /app
WORKDIR /app
COPY --from=build /build/target/wallet-1.0.0.jar wallet.jar
USER 10001:10001
ENV HOST=0.0.0.0 SPRING_H2_CONSOLE_ENABLED=false
EXPOSE 3000
ENTRYPOINT ["java", "-jar", "wallet.jar"]
