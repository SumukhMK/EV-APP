# Two stages: build the jar with a JDK, run it on a JRE. The runtime image
# carries no compiler, no Maven, no source and no ~/.m2 — about a quarter of
# the size, and a smaller thing to keep patched.

# ---------------------------------------------------------------------------
# 1 — build
# ---------------------------------------------------------------------------
FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /build

# Dependencies first, in their own layer. They change when pom.xml changes;
# source changes several times an hour. Copying the pom alone means a normal
# code edit reuses the downloaded dependencies instead of fetching them again.
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
# Windows checkouts may carry CRLF or lose the executable bit. The wrapper
# must have a Unix shebang and be executable inside the Linux build image.
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw
RUN ./mvnw -B -ntp dependency:go-offline

COPY src/ src/
# Tests are skipped here on purpose: they start a Postgres container through
# Testcontainers, and a build running inside Docker has no daemon to start it
# with. `./mvnw verify` on a machine or on CI is where they run — this image is
# built from code that already passed there.
RUN ./mvnw -B -ntp clean package -DskipTests

# Split the jar into layers by how often they change: dependencies almost
# never, application classes every build. A redeploy then ships the last layer
# instead of the whole 60MB jar.
#
# `jarmode=layertools` was removed in Spring Boot 4 — it fails with
# "Unsupported jarmode 'layertools'" — and `jarmode=tools` replaces it.
# `--launcher` is what keeps the four COPY lines below unchanged: without it
# the application layer is a thin jar with a Class-Path manifest, which needs
# a different ENTRYPOINT. With it the layout is the exploded BOOT-INF tree
# that JarLauncher expects.
#
# Nothing in CI catches a break here. CI builds the jar with Maven and never
# builds this image; only a deploy does.
RUN java -Djarmode=tools -jar target/*.jar extract --layers --launcher --destination extracted

# ---------------------------------------------------------------------------
# 2 — run
# ---------------------------------------------------------------------------
FROM eclipse-temurin:21-jre-alpine AS runtime
WORKDIR /app

# The receipt renderer uses the system font fallback for Indian rider names.
RUN apk add --no-cache font-noto font-noto-devanagari font-noto-kannada

# Not root. A container process that is compromised should not also own the
# filesystem it is standing on.
# OCR and PDF/AWT support, before USER app because apk needs root.
#   C19: Tesseract runs as a separate process (about 100-150 MB, freed on exit),
#        which is why the heap below is capped at 60% instead of 75%.
#   C20: the CLI, not Tess4J, because Tess4J's natives are glibc-only and this
#        image is Alpine (musl). tesseract-ocr-data-eng is the English model.
#   C21: PDFBox and AWT on a headless JRE need fontconfig and a font.
RUN apk add --no-cache tesseract-ocr tesseract-ocr-data-eng fontconfig ttf-dejavu

RUN addgroup -S app && adduser -S app -G app
USER app

COPY --from=build --chown=app:app /build/extracted/dependencies/ ./
COPY --from=build --chown=app:app /build/extracted/spring-boot-loader/ ./
COPY --from=build --chown=app:app /build/extracted/snapshot-dependencies/ ./
COPY --from=build --chown=app:app /build/extracted/application/ ./

EXPOSE 8080

# No `local` profile here. The container reads DB_URL, JWT_SECRET and the rest
# from the environment, exactly as a deployed environment will — so running it
# this way exercises the real configuration path, not the developer shortcut.
# ExitOnOutOfMemoryError: a JVM that has run out of heap is not a server
# any more — threads die mid-request, the pool wedges, and the health check
# keeps answering UP from whatever survived. Exiting hands the restart to the
# platform (Render restarts a crashed service) instead of leaving an
# instance that only the one person with console access can diagnose. The
# importer is bounded so this should never fire; it is here for whatever
# is not.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=60", "-Djava.awt.headless=true", "-XX:+ExitOnOutOfMemoryError", "org.springframework.boot.loader.launch.JarLauncher"]
