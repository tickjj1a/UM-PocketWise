FROM eclipse-temurin:17-jdk-alpine

WORKDIR /app

COPY src ./src
COPY web ./web
COPY data ./data

RUN mkdir -p out && javac -encoding UTF-8 -d out $(find src -name "*.java")

EXPOSE 8080

CMD ["java", "-cp", "out", "server.AppServer"]
