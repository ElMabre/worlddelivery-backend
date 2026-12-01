# Clúster Apache Kafka (3 Zookeeper + 3 Brokers) y Kafka UI

Arquitectura de streaming distribuido para **World Delivery** que complementa al clúster RabbitMQ existente sin interferir con su mensajería operacional.

## Arquitectura de alta disponibilidad

- **Ensemble Zookeeper (3 nodos)**: `zookeeper-1`, `zookeeper-2`, `zookeeper-3`. Con quórum de 3 nodos el clúster tolera la caída de 1 nodo manteniendo elección de líder, metadatos del clúster y coordinación de brokers.
- **Clúster Kafka (3 brokers)**: `kafka-1` (`:9092`), `kafka-2` (`:9093`), `kafka-3` (`:9094`). Configurado con `KAFKA_DEFAULT_REPLICATION_FACTOR=3`, `KAFKA_MIN_INSYNC_REPLICAS=2` y `KAFKA_AUTO_CREATE_TOPICS_ENABLE=false` para garantizar administración controlada y cero pérdida ante fallo de un broker.
- **Kafka UI**: `docker-compose.kafka-ui.yml` levanta `provectuslabs/kafka-ui` en el puerto `8090` (configurable) conectado a los 3 brokers y 3 nodos Zookeeper.

## Tópicos principales (3 particiones / 3 réplicas)

| Tópico | Particiones | Réplicas | `min.insync.replicas` | `cleanup.policy` | Retención | Propósito |
|---|---:|---:|---:|---|---|---|
| `wd.pedidos.eventos` | 3 | 3 | 2 | `delete` | 7 días (`604800000` ms) | Stream principal de eventos del ciclo de vida de pedidos, particionado por `pedidoId`. |
| `wd.pedidos.alertas` | 3 | 3 | 2 | `compact,delete` | 30 días (`2592000000` ms) | Eventos derivados y alertas operacionales/analíticas en tiempo real. |
| `wd.pedidos.eventos.dlt` | 3 | 3 | 2 | `delete` | 14 días (`1209600000` ms) | Dead Letter Topic para mensajes defectuosos tras agotar reintentos. |

## Levantar el clúster y Kafka UI

```bash
cd infra/kafka-cluster
cp .env.example .env

# 1. Levantar 3 Zookeeper + 3 Brokers Kafka
docker compose up -d --wait

# 2. Levantar Kafka UI
docker compose -f docker-compose.kafka-ui.yml up -d --wait

# 3. Inicializar y verificar los tópicos base
bash manage-kafka.sh init-topics
bash manage-kafka.sh status
```

## Administración CLI replicable

```bash
# Crear un tópico adicional
bash manage-kafka.sh create-topic wd.demo.streaming 3 3 86400000 delete

# Modificar retención de un tópico
bash manage-kafka.sh alter-config wd.demo.streaming retention.ms=172800000

# Inspeccionar un tópico y su configuración
bash manage-kafka.sh describe-topic wd.pedidos.eventos

# Consultar consumer groups y lag
bash manage-kafka.sh list-groups
bash manage-kafka.sh describe-group cg-analitica-pedidos

# Eliminar tópico de prueba
bash manage-kafka.sh delete-topic wd.demo.streaming
```
