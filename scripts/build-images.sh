#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
if [ "$(id -u)" = 0 ]; then echo "Ejecuta como usuario normal, sin sudo."; exit 1; fi
python3 scripts/prepare-jdbc.py
podman build -t localhost/examen-java:3 -f containers/java/Containerfile containers
podman build -t localhost/examen-python:4 -f containers/python/Containerfile containers
podman build -t localhost/examen-linux:2 containers/linux

podman build -t localhost/examen-spring:2 -f containers/spring/Containerfile containers
