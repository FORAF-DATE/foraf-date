# k6 image of one service's load scripts. Build it with SERVICE set to the folder of tests/load:
#   docker build -f tests/load/Dockerfile --build-arg SERVICE=ms-auth .
FROM grafana/k6:0.54.0

ARG SERVICE
# The report is written to a mounted folder, so run as root like the mounted-script setup did.
USER root
COPY tests/load/${SERVICE}/ /scripts/
ENTRYPOINT ["/bin/sh", "/scripts/run-k6.sh"]
