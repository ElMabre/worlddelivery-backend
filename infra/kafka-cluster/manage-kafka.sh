#!/usr/bin/env bash
set -euo pipefail

CONTAINER="${KAFKA_CLI_CONTAINER:-worlddelivery-kafka-1}"
BOOTSTRAP="${KAFKA_BOOTSTRAP_INTERNAL:-kafka-1:29092,kafka-2:29092,kafka-3:29092}"

run_kafka() {
  docker exec "$CONTAINER" "$@"
}

cmd="${1:-status}"
shift || true

case "$cmd" in
  init-topics)
    echo "Creando tópicos base del proyecto World Delivery (3 particiones, 3 réplicas)..."
    run_kafka kafka-topics --bootstrap-server "$BOOTSTRAP" --create --if-not-exists \
      --topic wd.pedidos.eventos \
      --partitions 3 \
      --replication-factor 3 \
      --config min.insync.replicas=2 \
      --config cleanup.policy=delete \
      --config retention.ms=604800000

    run_kafka kafka-topics --bootstrap-server "$BOOTSTRAP" --create --if-not-exists \
      --topic wd.pedidos.alertas \
      --partitions 3 \
      --replication-factor 3 \
      --config min.insync.replicas=2 \
      --config cleanup.policy=compact,delete \
      --config retention.ms=2592000000

    run_kafka kafka-topics --bootstrap-server "$BOOTSTRAP" --create --if-not-exists \
      --topic wd.pedidos.eventos.dlt \
      --partitions 3 \
      --replication-factor 3 \
      --config min.insync.replicas=2 \
      --config cleanup.policy=delete \
      --config retention.ms=1209600000

    echo "Tópicos verificados:"
    run_kafka kafka-topics --bootstrap-server "$BOOTSTRAP" --describe --topic wd.pedidos.eventos
    run_kafka kafka-topics --bootstrap-server "$BOOTSTRAP" --describe --topic wd.pedidos.alertas
    run_kafka kafka-topics --bootstrap-server "$BOOTSTRAP" --describe --topic wd.pedidos.eventos.dlt
    ;;

  status)
    echo "=== Estado del ensemble Zookeeper (3 nodos) ==="
    for zk in worlddelivery-zk-1 worlddelivery-zk-2 worlddelivery-zk-3; do
      mode=$(docker exec "$zk" bash -c "echo srvr | nc -w 2 localhost 2181 2>/dev/null | grep Mode" || echo "Mode: unavailable")
      echo "$zk -> $mode"
    done

    echo "=== Brokers registrados en el clúster ==="
    run_kafka kafka-broker-api-versions --bootstrap-server "$BOOTSTRAP" | grep -E "id: [0-9]+" || true

    echo "=== Tópicos y particiones ==="
    run_kafka kafka-topics --bootstrap-server "$BOOTSTRAP" --describe --exclude-internal

    echo "=== Consumer Groups y Lag ==="
    groups=$(run_kafka kafka-consumer-groups --bootstrap-server "$BOOTSTRAP" --list || true)
    if [[ -z "$groups" ]]; then
      echo "(Sin consumer groups activos)"
    else
      while IFS= read -r g; do
        [[ -n "$g" ]] || continue
        echo "--- Group: $g ---"
        run_kafka kafka-consumer-groups --bootstrap-server "$BOOTSTRAP" --describe --group "$g"
      done <<< "$groups"
    fi
    ;;

  create-topic)
    name="${1:?Uso: create-topic <nombre> [particiones=3] [replicas=3] [retention_ms=604800000] [cleanup_policy=delete]}"
    parts="${2:-3}"
    reps="${3:-3}"
    retention="${4:-604800000}"
    cleanup="${5:-delete}"
    run_kafka kafka-topics --bootstrap-server "$BOOTSTRAP" --create \
      --topic "$name" \
      --partitions "$parts" \
      --replication-factor "$reps" \
      --config min.insync.replicas=2 \
      --config "retention.ms=$retention" \
      --config "cleanup.policy=$cleanup"
    ;;

  alter-config)
    name="${1:?Uso: alter-config <topico> <clave=valor>}"
    kv="${2:?Uso: alter-config <topico> <clave=valor>}"
    run_kafka kafka-configs --bootstrap-server "$BOOTSTRAP" \
      --entity-type topics --entity-name "$name" \
      --alter --add-config "$kv"
    run_kafka kafka-configs --bootstrap-server "$BOOTSTRAP" \
      --entity-type topics --entity-name "$name" --describe
    ;;

  describe-topic)
    name="${1:?Uso: describe-topic <topico>}"
    run_kafka kafka-topics --bootstrap-server "$BOOTSTRAP" --describe --topic "$name"
    run_kafka kafka-configs --bootstrap-server "$BOOTSTRAP" --entity-type topics --entity-name "$name" --describe
    ;;

  delete-topic)
    name="${1:?Uso: delete-topic <topico>}"
    run_kafka kafka-topics --bootstrap-server "$BOOTSTRAP" --delete --topic "$name"
    ;;

  list-groups)
    run_kafka kafka-consumer-groups --bootstrap-server "$BOOTSTRAP" --list
    ;;

  describe-group)
    group="${1:?Uso: describe-group <consumer-group>}"
    run_kafka kafka-consumer-groups --bootstrap-server "$BOOTSTRAP" --describe --group "$group"
    ;;

  *)
    echo "Comandos disponibles: init-topics | status | create-topic | alter-config | describe-topic | delete-topic | list-groups | describe-group" >&2
    exit 1
    ;;
esac
