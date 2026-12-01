param(
  [ValidateSet('status','init-topics','list-groups')]
  [string]$Action = 'status'
)

$ErrorActionPreference = 'Stop'
$container = 'worlddelivery-kafka-1'
$bootstrap = 'kafka-1:29092,kafka-2:29092,kafka-3:29092'

function Invoke-KafkaCli([string[]]$ArgsList) {
  & docker exec $container @ArgsList
  if ($LASTEXITCODE -ne 0) { throw "Error ejecutando comando Kafka: $($ArgsList -join ' ')" }
}

if ($Action -eq 'init-topics') {
  Write-Host "Creando tópicos base de World Delivery (3 particiones, 3 réplicas)..." -ForegroundColor Cyan
  Invoke-KafkaCli @('kafka-topics','--bootstrap-server',$bootstrap,'--create','--if-not-exists','--topic','wd.pedidos.eventos','--partitions','3','--replication-factor','3','--config','min.insync.replicas=2','--config','cleanup.policy=delete','--config','retention.ms=604800000')
  Invoke-KafkaCli @('kafka-topics','--bootstrap-server',$bootstrap,'--create','--if-not-exists','--topic','wd.pedidos.alertas','--partitions','3','--replication-factor','3','--config','min.insync.replicas=2','--config','cleanup.policy=compact,delete','--config','retention.ms=2592000000')
  Invoke-KafkaCli @('kafka-topics','--bootstrap-server',$bootstrap,'--create','--if-not-exists','--topic','wd.pedidos.eventos.dlt','--partitions','3','--replication-factor','3','--config','min.insync.replicas=2','--config','cleanup.policy=delete','--config','retention.ms=1209600000')
  Invoke-KafkaCli @('kafka-topics','--bootstrap-server',$bootstrap,'--describe','--exclude-internal')
} elseif ($Action -eq 'list-groups') {
  Invoke-KafkaCli @('kafka-consumer-groups','--bootstrap-server',$bootstrap,'--list')
} else {
  Write-Host "=== Contenedores del clúster Kafka ===" -ForegroundColor Cyan
  docker ps --filter "name=worlddelivery-zk" --filter "name=worlddelivery-kafka" --format "table {{.Names}}`t{{.Status}}`t{{.Ports}}"
  Write-Host "`n=== Tópicos y réplicas ===" -ForegroundColor Cyan
  Invoke-KafkaCli @('kafka-topics','--bootstrap-server',$bootstrap,'--describe','--exclude-internal')
  Write-Host "`n=== Consumer Groups ===" -ForegroundColor Cyan
  $groups = & docker exec $container kafka-consumer-groups --bootstrap-server $bootstrap --list
  foreach ($g in $groups) {
    if (-not [string]::IsNullOrWhiteSpace($g)) {
      Write-Host "--- Group: $g ---" -ForegroundColor Yellow
      Invoke-KafkaCli @('kafka-consumer-groups','--bootstrap-server',$bootstrap,'--describe','--group',$g.Trim())
    }
  }
}
