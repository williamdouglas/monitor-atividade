<#
.SYNOPSIS
    Instala o Monitor de Atividade para o usuário atual e faz ele iniciar junto com o Windows.

.DESCRIPTION
    1. Gera o executável (scripts\empacotar.ps1), a não ser que -SemEmpacotar seja informado.
    2. Encerra a versão instalada, se estiver aberta.
    3. Copia o programa para %LOCALAPPDATA%\Programs\MonitorAtividade (não precisa de administrador).
    4. Cria o atalho "Monitor de Atividade" na pasta Inicializar do usuário.
       O Windows abre esse atalho em todo logon, inclusive depois de reiniciar ou desligar o computador.
    5. Inicia o programa (a não ser que -SemIniciar seja informado).

    Tempos e mensagens vêm do config\configuracao.txt do projeto, empacotado junto com o executável
    (instalado em %LOCALAPPDATA%\Programs\MonitorAtividade\app\configuracao.txt). Cada instalação substitui esse
    arquivo pela versão do projeto.

    Para mudar a configuração sem reinstalar, crie %LOCALAPPDATA%\Programs\MonitorAtividade\configuracao.txt
    (ou use "Editar configurações" no ícone da bandeja, que o cria): as chaves dele sobrescrevem as do arquivo
    empacotado, e a instalação não o apaga.

.EXAMPLE
    .\scripts\instalar.ps1
#>
param(
    [switch]$SemEmpacotar,
    [switch]$SemIniciar,
    [string]$JavaHome = $env:JAVA_HOME,
    [string]$Maven
)

$ErrorActionPreference = 'Stop'
$raiz = Split-Path -Parent $PSScriptRoot
$origem = Join-Path $raiz 'target\dist\MonitorAtividade'
$destino = Join-Path $env:LOCALAPPDATA 'Programs\MonitorAtividade'
$exe = Join-Path $destino 'MonitorAtividade.exe'
$configuracaoLocal = Join-Path $destino 'configuracao.txt'
$atalho = Join-Path ([Environment]::GetFolderPath('Startup')) 'Monitor de Atividade.lnk'

if (-not $SemEmpacotar) {
    & (Join-Path $PSScriptRoot 'empacotar.ps1') -JavaHome $JavaHome -Maven $Maven
}
if (-not (Test-Path (Join-Path $origem 'MonitorAtividade.exe'))) {
    throw "Executável não encontrado em $origem. Rode scripts\empacotar.ps1 antes."
}

# Encerra a cópia instalada que estiver em execução e o PowerShell auxiliar dela: enquanto rodam, eles travam
# os arquivos e a pasta de destino.
$emExecucao = @(Get-CimInstance Win32_Process -Filter "Name='MonitorAtividade.exe'" |
    Where-Object { $_.ExecutablePath -and $_.ExecutablePath.StartsWith($destino, [StringComparison]::OrdinalIgnoreCase) })
$auxiliares = @(Get-CimInstance Win32_Process -Filter "Name='powershell.exe'" |
    Where-Object { $emExecucao.ProcessId -contains $_.ParentProcessId })
foreach ($processo in $emExecucao + $auxiliares) {
    Stop-Process -Id $processo.ProcessId -Force -ErrorAction SilentlyContinue
    Wait-Process -Id $processo.ProcessId -Timeout 10 -ErrorAction SilentlyContinue
}

# Substitui o conteúdo da pasta (e não a pasta em si): se ela ainda existisse, Copy-Item criaria uma subpasta.
# A configuração local (configuracao.txt na raiz da pasta) é preservada.
Write-Host "Copiando para $destino ..."
New-Item -ItemType Directory -Force $destino | Out-Null
try {
    Get-ChildItem $destino -Force | Where-Object { $_.FullName -ne $configuracaoLocal } | Remove-Item -Recurse -Force
} catch {
    throw "Não foi possível limpar $destino ($($_.Exception.Message)). Feche o Monitor de Atividade e janelas abertas nessa pasta e tente de novo."
}
Copy-Item (Join-Path $origem '*') $destino -Recurse -Force

Write-Host "Criando o atalho de inicialização: $atalho"
$shell = New-Object -ComObject WScript.Shell
$lnk = $shell.CreateShortcut($atalho)
$lnk.TargetPath = $exe
$lnk.WorkingDirectory = $destino
$lnk.IconLocation = "$exe,0"
$lnk.Description = 'Monitor de Atividade: avisa quando o mouse e o teclado ficam parados'
$lnk.Save()

if (-not $SemIniciar) {
    Start-Process -FilePath $exe -WorkingDirectory $destino
    Write-Host 'Monitor de Atividade iniciado (ícone na área de notificação, perto do relógio).'
}
Write-Host 'Instalado. Ele vai iniciar sozinho a cada logon no Windows.'
Write-Host "Configuração base: $destino\app\configuracao.txt (origem: config\configuracao.txt do projeto)"
if (Test-Path $configuracaoLocal) {
    Write-Host "Configuração local (sobrescreve a base, mantida entre instalações): $configuracaoLocal"
} else {
    Write-Host "Para mudar sem reinstalar, crie $configuracaoLocal com as chaves que quiser sobrescrever."
}
Write-Host "Registros e log: $env:USERPROFILE\MonitorAtividade"
