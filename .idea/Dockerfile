FROM eclipse-temurin:21-jdk AS build
WORKDIR /app

RUN apt-get update && apt-get install -y --no-install-recommends maven && rm -rf /var/lib/apt/lists/*

COPY pom.xml .
RUN mvn dependency:go-offline

COPY src ./src
COPY web ./web

RUN mvn clean package -DskipTests
RUN java -cp target/app.jar com.microsoft.playwright.CLI install --with-deps chromium

FROM eclipse-temurin:21-jdk
WORKDIR /app

# Dependências do sistema para o Chromium rodar em modo headless sem faltar biblioteca
RUN apt-get update && apt-get install -y --no-install-recommends \
    libnss3 \
    libnspr4 \
    libatk1.0-0 \
    libatk-bridge2.0-0 \
    libcups2 \
    libdrm2 \
    libxkbcommon0 \
    libxcomposite1 \
    libxdamage1 \
    libxfixes3 \
    libxrandr2 \
    libgbm1 \
    libasound2t64 \
    libatspi2.0-0 \
    libwayland-client0 \
    && rm -rf /var/lib/apt/lists/*

COPY --from=build /app/target/app.jar ./app.jar
COPY --from=build /app/web ./web
COPY --from=build /root/.cache/ms-playwright /root/.cache/ms-playwright

ENV PLAYWRIGHT_BROWSERS_PATH=/root/.cache/ms-playwright
EXPOSE 8080

CMD ["sh", "-c", "java -Xmx384m -XX:+UseSerialGC -jar app.jar"]