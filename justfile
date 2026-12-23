# The recipe names are the same in every project.
default: check

install:
    ./gradlew assemble

# The pre-PR gate
check: lint test

test:
    ./gradlew test

lint:
    ./gradlew spotlessCheck compileTestJava

fmt:
    ./gradlew spotlessApply

# Both services: engine on :8081, the page on http://localhost:8080 (Ctrl+C stops both)
run:
    ./run.sh

# Both services in Docker; the engine port stays inside the compose network
up:
    docker compose up --build
