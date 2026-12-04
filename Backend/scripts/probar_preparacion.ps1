# Ejecutar desde PowerShell con Spring Boot y PostgreSQL iniciados.
# No borra PDF ni datos_json; crea tablas derivadas de auditoría y fragmentación.
$base = 'http://localhost:8080'
Write-Host 'Iniciando preparación de versiones PDF pendientes...'
$lote = Invoke-RestMethod -Method Post -Uri "$base/api/guias/preparacion/lotes"
Write-Host "Lote $($lote.lote_id), versiones pendientes $($lote.total)"

do {
    Start-Sleep -Seconds 2
    $estado = Invoke-RestMethod -Uri "$base/api/guias/preparacion/lotes/$($lote.lote_id)"
    Write-Host "Procesados $($estado.procesados)/$($estado.total) - Errores $($estado.errores) - $($estado.estado)"
} while ($estado.estado -eq 'EN_PROCESO')

$auditoria = Invoke-RestMethod -Uri "$base/api/guias/preparacion/auditoria"
$auditoria | ConvertTo-Json -Depth 8
Write-Host 'Fragmentos guía 3:'
Invoke-RestMethod -Uri "$base/api/guias/preparacion/documentos/GUIA/3/fragmentos?desde=1&limite=2" |
    Select-Object version_id, orden, pagina_inicio, pagina_fin, offset_inicio, offset_fin, sha256_texto |
    Format-Table
if ($estado.errores -gt 0) {
    Write-Warning 'El lote terminó con errores. Inspecciona el campo mensaje en /preparacion/lotes/{id}.'
}
