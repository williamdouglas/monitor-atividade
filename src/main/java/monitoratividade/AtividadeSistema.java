package monitoratividade;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Lê do Windows quanto tempo se passou desde a última tecla ou movimento do mouse em qualquer programa
 * (GetLastInputInfo), qual programa está em foco (GetForegroundWindow), se o computador está bloqueado e se há
 * reunião do Teams em andamento. Só o horário da atividade e o nome do programa são consultados; nenhuma tecla nem
 * título de janela é capturado.
 *
 * Usa um processo PowerShell oculto (script {@code atividade-sistema.ps1}, embutido no jar) porque o Java puro
 * não enxerga o que acontece fora das próprias janelas.
 */
final class AtividadeSistema {

    private static final String SCRIPT = "atividade-sistema.ps1";
    /** Leituras mais antigas que isso são descartadas (o PowerShell travou ou terminou). */
    private static final long LEITURA_VALIDA_MS = 3000;

    private final boolean disponivel;
    // Escritos pela thread que lê o PowerShell e lidos pela thread do Swing; volatile garante a visibilidade.
    private volatile long inativoMs = -1;
    private volatile Programa programa;
    private volatile boolean reuniaoTeams;
    private volatile boolean bloqueado;
    private volatile long ultimaLeitura;

    /** @param disponivel false quando não há como ler o Windows (só o mouse será monitorado) */
    private AtividadeSistema(boolean disponivel) {
        this.disponivel = disponivel;
    }

    /**
     * Inicia o PowerShell auxiliar e a thread que lê as respostas dele. O PowerShell termina junto com o programa
     * (pelo shutdown hook e, se o Java for encerrado à força, porque ele vigia o processo pai).
     *
     * @param intervaloMs intervalo entre as leituras feitas pelo PowerShell
     * @return leitor ativo, ou um leitor indisponível fora do Windows ou se o PowerShell não puder ser iniciado
     */
    static AtividadeSistema iniciar(int intervaloMs) {
        if (!System.getProperty("os.name", "").toLowerCase().startsWith("windows")) {
            return new AtividadeSistema(false);
        }
        try {
            // O script vai inteiro na linha de comando como bloco "& { ... } -Parametros". -EncodedCommand (texto
            // em UTF-16LE convertido para Base64) evita problemas com aspas e não depende da política de execução
            // de scripts, ao contrário de -File.
            String comando = "& {\n" + lerScript() + "\n} -PaiId " + ProcessHandle.current().pid()
                    + " -IntervaloMs " + intervaloMs;
            String codificado = Base64.getEncoder().encodeToString(comando.getBytes(StandardCharsets.UTF_16LE));
            Process processo = new ProcessBuilder("powershell", "-NoProfile", "-NonInteractive",
                    "-EncodedCommand", codificado)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
            Runtime.getRuntime().addShutdownHook(new Thread(processo::destroy));
            AtividadeSistema atividade = new AtividadeSistema(true);
            Thread leitor = new Thread(() -> atividade.ler(processo), "atividade-sistema");
            leitor.setDaemon(true);
            leitor.start();
            return atividade;
        } catch (IOException ex) {
            System.err.println("Não foi possível monitorar o teclado (" + ex.getMessage() + ").");
            return new AtividadeSistema(false);
        }
    }

    /** Conteúdo do script PowerShell embutido no jar, sem o BOM. */
    private static String lerScript() throws IOException {
        try (InputStream entrada = AtividadeSistema.class.getResourceAsStream(SCRIPT)) {
            if (entrada == null) {
                throw new IOException("script " + SCRIPT + " não encontrado no classpath");
            }
            String script = new String(entrada.readAllBytes(), StandardCharsets.UTF_8);
            // O arquivo tem BOM para o Windows PowerShell ler os acentos ao rodá-lo com -File.
            return script.startsWith("\uFEFF") ? script.substring(1) : script;
        }
    }

    /**
     * Lê as linhas do PowerShell até ele terminar, guardando a leitura mais recente. Formato de cada linha
     * (separada por TAB): ms inativo, reunião do Teams (1/0), bloqueado (1/0), processo, descrição.
     */
    private void ler(Process processo) {
        try (BufferedReader entrada = new BufferedReader(
                new InputStreamReader(processo.getInputStream(), StandardCharsets.UTF_8))) {
            String linha;
            while ((linha = entrada.readLine()) != null) {
                String[] partes = linha.split("\t", -1);
                try {
                    long ms = Long.parseLong(partes[0].trim());
                    reuniaoTeams = partes.length >= 2 && partes[1].trim().equals("1");
                    bloqueado = partes.length >= 3 && partes[2].trim().equals("1");
                    programa = partes.length >= 5 ? new Programa(partes[3].trim(), partes[4].trim()) : null;
                    inativoMs = ms;
                    ultimaLeitura = System.currentTimeMillis();
                } catch (NumberFormatException ignorado) {
                    // linha inesperada do PowerShell; espera a próxima leitura
                }
            }
        } catch (IOException ignorado) {
            // processo encerrado; o monitoramento segue só pelo mouse
        }
        System.err.println("Monitoramento do teclado e dos programas indisponível; seguindo apenas com o mouse.");
    }

    /** Indica se o PowerShell auxiliar foi iniciado (teclado e programas monitorados, além do mouse). */
    boolean disponivel() {
        return disponivel;
    }

    /** Indica se a última leitura do PowerShell é recente o bastante para ser usada. */
    private boolean leituraValida() {
        return System.currentTimeMillis() - ultimaLeitura <= LEITURA_VALIDA_MS;
    }

    /** Milissegundos desde a última entrada do usuário, ou -1 se a leitura não estiver disponível. */
    long msDesdeUltimaEntrada() {
        return leituraValida() ? inativoMs : -1;
    }

    /** Programa em foco, ou null se a leitura não estiver disponível. */
    Programa programaEmFoco() {
        return leituraValida() ? programa : null;
    }

    /** True se o Teams estiver usando o microfone (chamada ou reunião em andamento, mesmo com o áudio mutado). */
    boolean emReuniaoTeams() {
        return leituraValida() && reuniaoTeams;
    }

    /**
     * True se o computador estiver bloqueado: pelo indicador do PowerShell ou pela tela de bloqueio do Windows
     * (processo LockApp) em foco.
     */
    boolean computadorBloqueado() {
        if (!leituraValida()) {
            return false;
        }
        Programa atual = programa;
        return bloqueado || (atual != null && atual.processo().equalsIgnoreCase("LockApp"));
    }
}
