#!/bin/sh
set -eu
. /opt/start-db.sh
mkdir -p /work/examen
if [ -d /submission/salida ] && [ -d /salida ]; then
    cp -R /submission/salida/. /salida/
fi
cp /submission/examen/*.java /work/examen/
cd /work
if [ "${1:-}" = interactive ]; then
    javac -cp /opt/mysql-connector-j.jar -encoding UTF-8 -J-Xmx128m -d /work examen/*.java /opt/ExamInteractive.java
    exec java -Xmx192m -XX:MaxMetaspaceSize=96m -XX:ActiveProcessorCount=1 -cp /work:/opt/mysql-connector-j.jar ExamInteractive "$2"
fi
javac -cp /opt/mysql-connector-j.jar -encoding UTF-8 -J-Xmx128m -d /work examen/*.java
exec java -Xmx192m -XX:MaxMetaspaceSize=96m -XX:ActiveProcessorCount=1 -cp /work:/opt/mysql-connector-j.jar examen.Main < /submission/stdin.txt
