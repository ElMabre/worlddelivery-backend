# ms-kafka-admin

Microservicio Spring Boot (puerto `8084`) protegido mediante JWT de AWS Cognito (`Admin` / `SCOPE_resource-server-worlddelivery/admin`) para administrar el clúster Apache Kafka mediante `AdminClient` y consultar el resumen reactivo de streaming.

## Endpoints principales (`/api/kafka`)

- `GET /api/kafka/cluster` — Estado del clúster, broker controller y lista de brokers activos.
- `GET /api/kafka/topics` — Listado de tópicos con particiones, factor de replicación, ISR y configuraciones (`retention.ms`, `cleanup.policy`, `min.insync.replicas`).
- `GET /api/kafka/topics/{name}` — Detalle completo de un tópico.
- `POST /api/kafka/topics` — Crea un tópico validando nombre, particiones, réplicas, retención y política de limpieza.
- `PATCH /api/kafka/topics/{name}/config` — Actualiza configuraciones dinámicas (`retention.ms`, `cleanup.policy`, `min.insync.replicas`) y permite incrementar particiones.
- `DELETE /api/kafka/topics/{name}` — Elimina un tópico del clúster.
- `GET /api/kafka/consumer-groups` — Lista consumer groups con estado, miembros, offsets y **lag** por partición.
- `GET /api/kafka/consumer-groups/{groupId}` — Inspección detallada de un consumer group.
- `POST /api/kafka/topics/{name}/messages` — Publica un evento de prueba y devuelve partición y offset confirmados.
- `GET /api/kafka/streaming/resumen` — Consulta las métricas y alertas en tiempo real procesadas por `ms-operaciones`.
