<#
.SYNOPSIS
    Remove o Monitor de Atividade: atalho de inicialização, programa instalado e processo em execução.
    Os registros em %USERPROFILE%\MonitorAtividade são mantidos.
#>
$ErrorActionPreference = 'Stop'
$destino = Join-Path $env:LOCALAPPDATA 'Programs\MonitorAtividade'
$atalho = Join-Path ([Environment]::GetFolderPath('Startup')) 'Monitor de Atividade.lnk'

if (Test-Path $atalho) {
    Remove-Item $atalho -Force
    Write-Host "Atalho de inicialização removido: $atalho"
}

# Encerra o programa instalado e o PowerShell auxiliar dele, que travam os arquivos e a pasta enquanto rodam.
$emExecucao = @(Get-CimInstance Win32_Process -Filter "Name='MonitorAtividade.exe'" |
    Where-Object { $_.ExecutablePath -and $_.ExecutablePath.StartsWith($destino, [StringComparison]::OrdinalIgnoreCase) })
$auxiliares = @(Get-CimInstance Win32_Process -Filter "Name='powershell.exe'" |
    Where-Object { $emExecucao.ProcessId -contains $_.ParentProcessId })
foreach ($processo in $emExecucao + $auxiliares) {
    Stop-Process -Id $processo.ProcessId -Force -ErrorAction SilentlyContinue
    Wait-Process -Id $processo.ProcessId -Timeout 10 -ErrorAction SilentlyContinue
}

if (Test-Path $destino) {
    Remove-Item $destino -Recurse -Force
    Write-Host "Programa removido: $destino"
}
Write-Host "Desinstalado. Os registros continuam em $env:USERPROFILE\MonitorAtividade"
