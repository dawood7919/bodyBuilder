# Build:  docker build -f backend/Dockerfile -t myform-backend .   (run from the repository root)
FROM eclipse-temurin:17-jdk AS build
WORKDIR /src
COPY . .
RUN ./gradlew --no-daemon -PskipAndroid=true :backend:installDist

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /src/backend/build/install/backend /app
RUN useradd --system --uid 10001 myform && chown -R myform /app
USER myform
EXPOSE 8080
ENV PORT=8080
ENTRYPOINT ["/app/bin/backend"]
