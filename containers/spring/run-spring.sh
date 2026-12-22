#!/bin/sh
set -eu
cd /work
exec > /work/console.log 2>&1
printf compiling > /work/state
mkdir -p classes
find src/main/java -type f -name '*.java' > /work/sources.txt
if ! timeout 45 javac -J-Xmx128m -encoding UTF-8 -parameters -proc:none -cp '/opt/lib/*' -d /work/classes @/work/sources.txt; then
 printf failed > /work/state
 exit 1
fi
printf starting > /work/state
# Connection values remain environment variables; JVM arguments contain placeholders only.
if [ "${AULA_DB_ENABLED:-}" = 1 ]; then
 . /opt/start-db.sh
 jvm_heap=256m
 jvm_meta=160m
 set -- "$@" '--spring.datasource.url=${AULA_DB_URL}' '--spring.datasource.username=${AULA_DB_USER}' '--spring.datasource.password=${AULA_DB_PASSWORD}' \
  --spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver --spring.datasource.hikari.maximum-pool-size=2 --spring.datasource.hikari.minimum-idle=0 \
  --spring.datasource.hikari.connection-timeout=5000 --spring.datasource.hikari.validation-timeout=3000 --spring.jpa.open-in-view=false \
  "--spring.jpa.hibernate.ddl-auto=${AULA_JPA_DDL:-update}" --spring.sql.init.mode=never
else
 jvm_heap=192m
 jvm_meta=96m
 set -- "$@" --spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration,org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration,org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration
fi
main_class=$1
context=$2
shift 2
set +e
java -Xmx"$jvm_heap" -XX:MaxMetaspaceSize="$jvm_meta" -XX:ActiveProcessorCount=2 -cp '/work/classes:/opt/lib/*:/work/src/main/resources' "$main_class" "$@" \
 --server.address=127.0.0.1 --server.port=8080 --server.servlet.context-path="$context" \
 --server.tomcat.threads.max=8 --server.tomcat.threads.min-spare=1 --server.tomcat.accept-count=16 \
 --spring.thymeleaf.cache=false --spring.thymeleaf.prefix=file:/work/src/main/resources/templates/ \
 --spring.web.resources.static-locations=file:/work/src/main/resources/static/ --spring.web.resources.cache.period=0 \
 --spring.web.resources.chain.cache=false --spring.main.banner-mode=off --server.error.include-stacktrace=never
printf failed > /work/state
