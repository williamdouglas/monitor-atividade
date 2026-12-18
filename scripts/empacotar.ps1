<#
.SYNOPSIS
    Compila o projeto e gera o executável MonitorAtividade.exe (com Java embutido) em target\dist\MonitorAtividade.

.DESCRIPTION
    1. mvn package  -> target\monitor-atividade.jar
    2. jpackage     -> target\dist\MonitorAtividade\MonitorAtividade.exe (não exige Java instalado para rodar)

    O config\configuracao.txt do projeto vai junto (target\dist\MonitorAtividade\app\configuracao.txt) e é a
    configuração base do executável. Se existir um configuracao.txt na pasta do executável (ao lado do
    MonitorAtividade.exe), as chaves dele sobrescrevem as da base.

    Requer JDK 21+ (jpackage) e Maven. Ambos são procurados no PATH, em JAVA_HOME/MAVEN_HOME ou podem
    ser informados pelos parâmetros.

.EXAMPLE
    .\scripts\empacotar.ps1
.EXAMPLE
    .\scripts\empacotar.ps1 -JavaHome C:\dev\tools\jdk-21.0.11 -Maven C:\dev\tools\apache-maven-3.9.15\bin\mvn.cmd
#>
param(
    [string]$JavaHome = $env:JAVA_HOME,
    [string]$Maven
)

$ErrorActionPreference = 'Stop'
$raiz = Split-Path -Parent $PSScriptRoot
$versao = '1.0.0'

function Localizar($nome, $candidatos) {
    foreach ($c in $candidatos) {
        if ($c -and (Test-Path $c)) { return (Resolve-Path $c).Path }
    }
    $cmd = Get-Command $nome -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    throw "Não encontrei '$nome'. Informe o caminho pelos parâmetros do script ou adicione-o ao PATH."
}

$jpackage = Localizar 'jpackage' @($(if ($JavaHome) { Join-Path $JavaHome 'bin\jpackage.exe' }))
$mvn = Localizar 'mvn' @($Maven, $(if ($env:MAVEN_HOME) { Join-Path $env:MAVEN_HOME 'bin\mvn.cmd' }))
if (-not $env:JAVA_HOME) {
    # O Maven precisa de JAVA_HOME; usa o JDK do jpackage.
    $env:JAVA_HOME = Split-Path -Parent (Split-Path -Parent $jpackage)
}

Write-Host "Compilando com $mvn ..."
Push-Location $raiz
try {
    & $mvn -q -B package
    if ($LASTEXITCODE -ne 0) { throw "Falha no build do Maven (código $LASTEXITCODE)." }

    $configuracao = Join-Path $raiz 'config\configuracao.txt'
    if (-not (Test-Path $configuracao)) { throw "Arquivo de configuração não encontrado: $configuracao" }

    $entrada = Join-Path $raiz 'target\jpackage-entrada'
    $destino = Join-Path $raiz 'target\dist'
    Remove-Item $entrada, $destino -Recurse -Force -ErrorAction SilentlyContinue
    New-Item -ItemType Directory -Force $entrada | Out-Null
    Copy-Item (Join-Path $raiz 'target\monitor-atividade.jar') $entrada
    Copy-Item $configuracao $entrada

    Write-Host "Gerando o executável com $jpackage ..."
    & $jpackage --type app-image `
        --name MonitorAtividade `
        --app-version $versao `
        --vendor 'Pessoal' `
        --description 'Monitor de Atividade' `
        --input $entrada `
        --main-jar monitor-atividade.jar `
        --main-class monitoratividade.MonitorAtividade `
        --add-modules java.desktop `
        --java-options '-Dmonitoratividade.log=true' `
        --java-options '-Dmonitoratividade.config=$APPDIR\configuracao.txt' `
        --java-options '-Dmonitoratividade.config.local=$APPDIR\..\configuracao.txt' `
        --icon (Join-Path $raiz 'src\main\packaging\MonitorAtividade.ico') `
        --dest $destino
    if ($LASTEXITCODE -ne 0) { throw "Falha no jpackage (código $LASTEXITCODE)." }
} finally {
    Pop-Location
}

$exe = Join-Path $raiz 'target\dist\MonitorAtividade\MonitorAtividade.exe'
Write-Host "Executável gerado: $exe"
