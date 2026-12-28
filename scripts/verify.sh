#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")/.."
(cd web && npm ci && npm run build)
mvn -B -ntp clean package
mkdir -p examples/target
javac -encoding UTF-8 -d examples/target examples/*.java
java -cp examples/target Labs all
python3 mcp/test_stdio.py
python3 worker/reviewer.py --self-test
java -jar target/agent-in-depth.jar --spring.profiles.active=walkthrough --spring.datasource.url='jdbc:h2:mem:walkthrough;MODE=PostgreSQL' --report.ollama.enabled=false
