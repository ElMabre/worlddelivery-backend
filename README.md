# World Delivery | Backend

Proyecto Maven con cinco microservicios Spring Boot 4.1.1. Los módulos compilan para Java 17. El flujo de pedidos combina PostgreSQL, RabbitMQ (mensajería operacional con colas quorum y DLQ) y Apache Kafka (streaming y analítica en tiempo real).

| Microservicio | Puerto | Responsabilidad |
|---|---:|---|
| [ms-pedidos](ms-pedidos/README.md) | 8080 | API de pedidos, persistencia JPA, outbox RabbitMQ y productor Kafka (`wd.pedidos.eventos`) |
| [ms-operaciones](ms-operaciones/README.md) | 8081 | Topología y consumidores RabbitMQ + tópicos/consumidores/productor Kafka (`wd.pedidos.eventos`, `wd.pedidos.alertas`, DLT) |
| [ms-rabbit-admin](ms-rabbit-admin/README.md) | 8082 | API de administración de colas, exchanges y bindings |
| [ms-usuarios](ms-usuarios/README.md) | 8083 | Usuarios y grupos del User Pool mediante AWS SDK v2 |
| [ms-kafka-admin](ms-kafka-admin/README.md) | 8084 | API de administración Kafka (`AdminClient`: clúster, tópicos, configs, consumer groups/lag y resumen de streaming) |

## Flujo de un pedido

`ms-pedidos` guarda el pedido y las entregas pendientes en una misma transacción. Un publicador envía los eventos a RabbitMQ y retira cada entrega del outbox cuando el broker confirma la publicación y no la devuelve por falta de ruta. La creación de un pedido genera dos entregas con el mismo `eventId`: una para despacho y otra para auditoría.

`ms-operaciones` guarda un resultado por dominio y `eventId` antes de confirmar el mensaje. Los errores recuperables admiten hasta tres intentos en la misma entrega. Los mensajes inválidos y los que agotan sus intentos se rechazan sin reencolado y se enrutan a la DLQ del dominio.

En paralelo, tras confirmar cada transacción JPA (`AFTER_COMMIT`), `ms-pedidos` publica el evento en el tópico Kafka `wd.pedidos.eventos` usando `pedidoId` como clave de partición. En `ms-operaciones`, los consumer groups `cg-analitica-pedidos` y `cg-monitor-alertas` leen el flujo en paralelo; el monitor espera la confirmación del broker al publicar alertas en `wd.pedidos.alertas` antes de confirmar el offset (reintentando y derivando a `wd.pedidos.eventos.dlt` ante fallos), y `cg-registro-alertas` consolida las alertas reactivas.

## Compilación y pruebas

Desde la raíz del backend, con un JDK 21 para reproducir el entorno de compilación:

```powershell
.\mvnw.cmd test
.\mvnw.cmd package
```

Cada módulo genera su JAR en `target/`. Las pruebas usan H2, dobles de Cognito y RabbitMQ y archivos temporales. La validación de RDS y del broker real se realiza por separado.

## Ejecución y despliegue

1. Levantar el [clúster de RabbitMQ](infra/rabbitmq-cluster/README.md) (2 nodos) y verificar que ambos nodos estén activos.
2. Levantar el [clúster de Apache Kafka y Kafka UI](infra/kafka-cluster/README.md) (3 nodos Zookeeper, 3 brokers Kafka y Kafka UI en el puerto `8090`).
3. Configurar las variables de cada proceso según su `application.yml`. Arrancar `ms-operaciones` para declarar la topología RabbitMQ y los tópicos Kafka.
4. Iniciar `ms-pedidos` con PostgreSQL (RDS), `ms-usuarios`, `ms-rabbit-admin` y `ms-kafka-admin` con los parámetros de Cognito configurados.

En AWS, la REST API (`worlddelivery-api`) usa el stage `Deploy1_Ev` e integra las rutas `/api/pedidos`, `/api/usuarios`, `/api/rabbitmq` y `/api/kafka` con sus servicios en EC2. Cognito emite los access tokens. Las [unidades systemd y plantillas de despliegue](infra/deploy/README.md) están en `infra/deploy/`.

El clúster de dos nodos necesita ambos miembros para mantener el quorum. Los resultados de los consumidores residen en disco local. El modelo de datos usa validación de esquema en operación y no incluye migraciones versionadas.
