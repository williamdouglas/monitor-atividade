<#
.SYNOPSIS
    Auxiliar do Monitor de Atividade: informa ao Java dados do Windows que o Java puro não enxerga.

.DESCRIPTION
    A cada intervalo escreve uma linha, com os campos separados por TAB:

        ms desde a última entrada <TAB> reunião no Teams (1/0) <TAB> computador bloqueado (1/0) <TAB> processo em foco <TAB> descrição

    Só consulta o horário da última tecla/movimento do mouse e o nome do programa em foco;
    nenhuma tecla digitada nem título de janela é lido.
    Termina sozinho quando o processo pai (PaiId) é encerrado.

.EXAMPLE
    powershell -NoProfile -ExecutionPolicy Bypass -File atividade-sistema.ps1 -PaiId $PID
#>
param(
    [Parameter(Mandatory = $true)][int]$PaiId,
    [int]$IntervaloMs = 500
)

[Console]::OutputEncoding = New-Object Text.UTF8Encoding $false

Add-Type -Namespace MonitorAtividade -Name Win32 -MemberDefinition @'
[StructLayout(LayoutKind.Sequential)] public struct LII { public uint cbSize; public uint dwTime; }
[DllImport("user32.dll")] static extern bool GetLastInputInfo(ref LII p);
public static uint Ms() {
    LII l = new LII(); l.cbSize = 8; GetLastInputInfo(ref l);
    return unchecked((uint)Environment.TickCount - l.dwTime);
}
[DllImport("user32.dll")] public static extern IntPtr GetForegroundWindow();
[DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(IntPtr h, out uint pid);
// Com o computador bloqueado, a area de trabalho de entrada e a do Winlogon e nao pode ser ativada.
[DllImport("user32.dll")] static extern IntPtr OpenInputDesktop(uint f, bool i, uint a);
[DllImport("user32.dll")] static extern bool SwitchDesktop(IntPtr h);
[DllImport("user32.dll")] static extern bool CloseDesktop(IntPtr h);
public static int Bloqueado() {
    IntPtr h = OpenInputDesktop(0, false, 0x100);
    if (h == IntPtr.Zero) return 1;
    try { return SwitchDesktop(h) ? 0 : 1; } finally { CloseDesktop(h); }
}
'@

# Enquanto um app usa o microfone, o Windows deixa LastUsedTimeStop = 0 na chave do app.
$micro = 'Software\Microsoft\Windows\CurrentVersion\CapabilityAccessManager\ConsentStore\microphone'

function EmUso($chave, $nome) {
    $s = $chave.OpenSubKey($nome)
    if (-not $s) { return $false }
    try {
        $ini = $s.GetValue('LastUsedTimeStart')
        $fim = $s.GetValue('LastUsedTimeStop')
        return ($ini -ne $null -and $fim -ne $null -and [long]$ini -gt 0 -and [long]$fim -eq 0)
    } finally { $s.Close() }
}

# 1 se o Teams (novo ou clássico) estiver usando o microfone: chamada ou reunião em andamento, mesmo mutado.
function EmReuniaoTeams {
    $r = [Microsoft.Win32.Registry]::CurrentUser.OpenSubKey($micro)
    if (-not $r) { return 0 }
    try {
        foreach ($k in $r.GetSubKeyNames()) {
            if ($k -like 'MSTeams_*' -and (EmUso $r $k)) { return 1 }
        }
        $np = $r.OpenSubKey('NonPackaged')
        if ($np) {
            try {
                foreach ($k in $np.GetSubKeyNames()) {
                    if ($k -match '#(ms-)?teams\.exe$' -and (EmUso $np $k)) { return 1 }
                }
            } finally { $np.Close() }
        }
    } catch {
    } finally { $r.Close() }
    return 0
}

$pai = [Diagnostics.Process]::GetProcessById($PaiId)
$descricoes = @{}
$ciclo = 0
$reuniao = 0

while (-not $pai.HasExited) {
    # O registro muda pouco: consulta a cada 4 leituras (2 s).
    if ($ciclo % 4 -eq 0) { $reuniao = EmReuniaoTeams }
    $ciclo++

    $id = [uint32]0
    [void][MonitorAtividade.Win32]::GetWindowThreadProcessId([MonitorAtividade.Win32]::GetForegroundWindow(), [ref]$id)
    if ($id -eq 0) { $foco = "(nenhum)`t" }
    elseif ($id -eq $PaiId) { $foco = "MonitorAtividade`tMonitorAtividade" }
    else {
        try {
            $p = [Diagnostics.Process]::GetProcessById($id)
            $n = $p.ProcessName
            if (-not $descricoes.ContainsKey($n)) {
                $d = ''
                try { $d = $p.MainModule.FileVersionInfo.FileDescription } catch {}
                $descricoes[$n] = "$d".Trim()
            }
            $foco = "$n`t" + $descricoes[$n]
        } catch { $foco = "(desconhecido)`t" }
    }

    [Console]::Out.WriteLine([string][MonitorAtividade.Win32]::Ms() + "`t$reuniao`t" `
        + [MonitorAtividade.Win32]::Bloqueado() + "`t" + $foco)
    [Console]::Out.Flush()
    Start-Sleep -Milliseconds $IntervaloMs
}
