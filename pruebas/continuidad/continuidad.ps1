$ErrorActionPreference='Continue'
$base='C:\Users\USER\Desktop\INTEGRADOR_2\sgp_docker'
$out='C:\Users\USER\Desktop\INTEGRADOR_2\ev17\continuidad.txt'
Set-Location $base
Add-Content .env "SGP_DOMINIO=localhost"
Add-Content .env "COMPOSE_FILE=docker-compose.yml;docker-compose.prod.yml"
Add-Content .env "COMPOSE_PATH_SEPARATOR=;"
$L=New-Object System.Collections.ArrayList
function Log($t){ [void]$L.Add(("[{0}] {1}" -f (Get-Date -Format 'HH:mm:ss'),$t)) }
function Run($cmd){ Log "> $cmd"; $r = cmd /c "$cmd 2>&1"; foreach($x in $r){ if($x){ [void]$L.Add("   $x") } } }
Run 'docker compose up -d postgres backup'
for($i=0;$i -lt 30;$i++){ $s=(docker inspect -f '{{.State.Health.Status}}' sgp-postgres-1 2>$null); if($s -eq 'healthy'){break}; Start-Sleep 3 }
Log "postgres: $s"
Run 'docker compose ps --format "table {{.Name}}\t{{.Service}}\t{{.Status}}"'
Run 'docker compose exec -T postgres psql -U postgres -c "\l" -t -A -F" | "'
Log '--- 1. Datos de prueba en sgp_clientes'
Run 'docker compose exec -T postgres psql -U postgres -d sgp_clientes -c "create table prueba_continuidad(id int, nota text); insert into prueba_continuidad values (1,''cliente A''),(2,''cliente B''),(3,''cliente C''); select count(*) as filas from prueba_continuidad;"'
Log '--- 2. Copia de seguridad a pedido (servicio backup)'
$t0=Get-Date
Run 'docker compose exec -T backup /bin/bash /backup.sh ahora'
Run 'docker compose exec -T backup ls -lh /backups'
$d=(docker compose exec -T backup sh -c "ls -d /backups/sgp-* | tail -1").Trim()
Run "docker compose exec -T backup ls -lh $d"
Log '--- 3. Simulacro de perdida: se borra la tabla'
Run 'docker compose exec -T postgres psql -U postgres -d sgp_clientes -c "drop table prueba_continuidad;"'
Run 'docker compose exec -T postgres psql -U postgres -d sgp_clientes -c "select count(*) from prueba_continuidad;"'
Log '--- 4. Restauracion (mismo comando de scripts/restaurar-backup.sh)'
$t1=Get-Date
$dump = "$d/sgp_clientes.dump"
Run "docker compose exec -T backup cat $dump > $base\ev_sgp_clientes.dump"
Run "cmd /c ""docker compose exec -T postgres pg_restore -U postgres -d sgp_clientes --clean --if-exists --exit-on-error < $base\ev_sgp_clientes.dump"""
Run 'docker compose exec -T postgres psql -U postgres -d sgp_clientes -c "select * from prueba_continuidad order by id;"'
$t2=Get-Date
Log ("Tiempo de restauracion de la base: {0:N1} s" -f ($t2-$t1).TotalSeconds)
Log ("Tiempo total copia+perdida+restauracion: {0:N1} s" -f ($t2-$t0).TotalSeconds)
$L | Out-File $out -Encoding utf8
