package monitoratividade;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Ponto de entrada do Monitor de Atividade (Windows).
 *
 * <p>Avisa com janela e alarme quando o mouse e o teclado ficam parados além do limite, avisa após um tempo de
 * uso do navegador e registra em CSV quanto tempo cada programa ficou em foco. Não avisa inatividade durante
 * reuniões do Teams nem com o computador bloqueado. Tempos e mensagens vêm de {@link Configuracao}; a lógica do
 * monitoramento está em {@link Monitor}.
 *
 * <p>Uso:
 * <pre>
 * MonitorAtividade                        inicia o monitoramento
 * MonitorAtividade --resumo [AAAA-MM-DD]  mostra o tempo por programa no dia (padrão: hoje)
 * </pre>
 * Com {@code -Dmonitoratividade.log=true} (usado pelo executável, que não tem console) as mensagens vão para
 * %USERPROFILE%\MonitorAtividade\monitor.log.
 */
public final class MonitorAtividade {

    private static final DateTimeFormatter DATA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");

    /** Trava do arquivo monitor.lock; guardada em campo para valer enquanto o programa estiver aberto. */
    private static FileLock instanciaUnica;

    private MonitorAtividade() {
    }

    /**
     * Inicia o monitoramento, ou mostra o resumo do dia com {@code --resumo}.
     *
     * @param args {@code --resumo [AAAA-MM-DD]} ou nenhum
     */
    public static void main(String[] args) {
        if (args.length > 0 && args[0].equals("--resumo")) {
            LocalDate data = args.length > 1 ? LocalDate.parse(args[1]) : LocalDate.now();
            System.out.println(RegistroFoco.resumo(data).stripTrailing());
            return;
        }

        if (GraphicsEnvironment.isHeadless()) {
            System.err.println("Ambiente sem interface gráfica: não é possível monitorar o mouse.");
            System.exit(1);
        }
        if (Boolean.getBoolean("monitoratividade.log")) {
            redirecionarSaidaParaLog();
        }
        if (args.length > 0) {
            System.err.println("Parâmetros ignorados: tempos e mensagens ficam em " + Configuracao.origem());
        }
        if (!travarInstanciaUnica()) {
            System.err.println("O Monitor de Atividade já está em execução.");
            JOptionPane.showMessageDialog(null, "O Monitor de Atividade já está em execução.\n"
                    + "Use o ícone na área de notificação (perto do relógio) para ver o resumo ou sair.",
                    "Monitor de Atividade", JOptionPane.INFORMATION_MESSAGE);
            System.exit(0);
        }

        SwingUtilities.invokeLater(() -> new Monitor().iniciar());
    }

    /** Data e hora atuais no formato dd/MM/yyyy HH:mm:ss, para as mensagens do log. */
    static String agoraFormatado() {
        return LocalDateTime.now().format(DATA_HORA);
    }

    /**
     * Garante que só uma cópia rode por vez, travando o arquivo monitor.lock. O Windows libera a trava quando o
     * processo termina, mesmo se ele for encerrado à força.
     *
     * @return false se outra cópia já estiver em execução
     */
    private static boolean travarInstanciaUnica() {
        try {
            Files.createDirectories(RegistroFoco.PASTA);
            FileChannel canal = FileChannel.open(RegistroFoco.PASTA.resolve("monitor.lock"),
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            instanciaUnica = canal.tryLock();
            if (instanciaUnica == null) {
                canal.close();
                return false;
            }
            return true;
        } catch (IOException ex) {
            // Sem como travar (ex.: pasta sem permissão): segue sem a verificação.
            System.err.println("Não foi possível verificar outra instância: " + ex.getMessage());
            return true;
        }
    }

    /** Envia a saída padrão e a de erros para %USERPROFILE%\MonitorAtividade\monitor.log (acrescentando). */
    private static void redirecionarSaidaParaLog() {
        try {
            Files.createDirectories(RegistroFoco.PASTA);
            PrintStream log = new PrintStream(new FileOutputStream(
                    RegistroFoco.PASTA.resolve("monitor.log").toFile(), true), true, StandardCharsets.UTF_8);
            System.setOut(log);
            System.setErr(log);
            log.println();
            log.println("== Início: " + agoraFormatado());
        } catch (IOException ex) {
            // Sem log: as mensagens continuam na saída padrão.
        }
    }
}
