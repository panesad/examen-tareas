# Sourced before launching the student's program. Stays inside a network=none namespace.
if [ -n "${AULA_DB_SOCKET:-}" ]; then
    python3 -I -B /opt/aula-db-proxy.py >/dev/null 2>&1 &
    db_proxy_pid=$!
    db_attempt=0
    until [ -f /tmp/aula-db-ready ]; do
        db_attempt=$((db_attempt+1))
        if ! kill -0 "$db_proxy_pid" 2>/dev/null || [ "$db_attempt" -gt 50 ]; then
            echo 'No se pudo preparar la conexión a la base de datos.' >&2
            exit 1
        fi
        sleep 0.1
    done
fi
