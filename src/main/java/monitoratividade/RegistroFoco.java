package monitoratividade;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Grava em CSV (um arquivo por dia, em {@link #PASTA}) os períodos em que cada programa ficou em foco.
 * Períodos longos são gravados em blocos de até 5 minutos para o arquivo ficar sempre atualizado.
 *
 * <p>Colunas: início; fim; duração em segundos; processo; programa. Situações sem programa (inatividade, reunião
 * do Teams, computador bloqueado) usam os "programas" especiais {@link #INATIVO}, {@link #REUNIAO_TEAMS} e
 * {@link #BLOQUEADO}.
 */
final class RegistroFoco {

    /** Período sem mouse e teclado além do limite. */
    static final Programa INATIVO = new Programa("(inativo)", "(inativo)");
    /** Período sem mouse e teclado durante reunião do Teams. */
    static final Programa REUNIAO_TEAMS = new Programa("(reuniao-teams)", "(reunião no Teams)");
    /** Período com o computador bloqueado. */
    static final Programa BLOQUEADO = new Programa("(bloqueado)", "(computador bloqueado)");
    /** Pasta dos registros, do log e (fora do executável) da configuração: %USERPROFILE%\MonitorAtividade. */
    static final Path PASTA = Path.of(System.getProperty("user.home"), "MonitorAtividade");

    private static final long BLOCO_MAXIMO_MS = 5 * 60 * 1000;
    private static final String CABECALHO = "inicio;fim;duracao_segundos;processo;programa";
    private static final DateTimeFormatter DATA_HORA = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** Programa do período em andamento; null quando não há período aberto. */
    private Programa atual;
    /** Início do período em andamento (ou do bloco atual, em períodos longos). */
    private long inicio;

    /** Cria o registro sem período em andamento; o primeiro {@link #atualizar} abre o primeiro período. */
    RegistroFoco() {
    }

    /**
     * Informa o que o usuário está fazendo agora. Se mudou, grava o período anterior e abre um novo; se não
     * mudou, só grava um bloco quando o período passa de 5 minutos.
     *
     * @param programa programa em foco (ou um dos especiais)
     * @param desde    momento em que o programa passou a valer; para a inatividade é o momento da última
     *                 atividade, que fica no passado
     * @param agora    momento da leitura
     */
    synchronized void atualizar(Programa programa, long desde, long agora) {
        if (programa.equals(atual)) {
            if (agora - inicio >= BLOCO_MAXIMO_MS) {
                gravar(atual, inicio, agora);
                inicio = agora;
            }
            return;
        }
        // A troca não pode ser anterior ao início do período atual (já gravado ou em andamento).
        long troca = atual == null ? desde : Math.max(desde, inicio);
        if (atual != null) {
            gravar(atual, inicio, troca);
        }
        atual = programa;
        inicio = troca;
    }

    /** Grava o período em andamento até agora, sem encerrá-lo (usado antes de mostrar o resumo). */
    synchronized void salvarParcial() {
        if (atual != null) {
            long agora = System.currentTimeMillis();
            gravar(atual, inicio, agora);
            inicio = agora;
        }
    }

    /** Grava e fecha o período em andamento (ao sair do programa ou quando a leitura do Windows falha). */
    synchronized void encerrar() {
        if (atual != null) {
            gravar(atual, inicio, System.currentTimeMillis());
            atual = null;
        }
    }

    /** Acrescenta uma linha ao CSV do dia em que o período começou, criando o arquivo com cabeçalho se preciso. */
    private static void gravar(Programa programa, long de, long ate) {
        long segundos = Math.round((ate - de) / 1000.0);
        if (segundos <= 0) {
            return;
        }
        LocalDateTime inicio = LocalDateTime.ofInstant(Instant.ofEpochMilli(de), ZoneId.systemDefault());
        LocalDateTime fim = LocalDateTime.ofInstant(Instant.ofEpochMilli(ate), ZoneId.systemDefault());
        Path arquivo = arquivoDo(inicio.toLocalDate());
        String linha = String.join(";", inicio.format(DATA_HORA), fim.format(DATA_HORA), String.valueOf(segundos),
                semSeparador(programa.processo()), semSeparador(programa.nome())) + "\r\n";
        try {
            Files.createDirectories(PASTA);
            if (Files.notExists(arquivo)) {
                // BOM para o Excel reconhecer UTF-8 (acentos) ao abrir o CSV.
                linha = "\uFEFF" + CABECALHO + "\r\n" + linha;
            }
            Files.writeString(arquivo, linha, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ex) {
            System.err.println("Não foi possível gravar o registro em " + arquivo + ": " + ex.getMessage());
        }
    }

    /**
     * Caminho do CSV de um dia: atividade-AAAA-MM-DD.csv.
     *
     * @param data dia desejado
     * @return arquivo do dia (pode ainda não existir)
     */
    static Path arquivoDo(LocalDate data) {
        return PASTA.resolve("atividade-" + data + ".csv");
    }

    /**
     * Tempo total por programa no dia, em ordem decrescente, já formatado para exibição.
     *
     * @param data dia desejado
     * @return texto com uma linha por programa e o total, ou o motivo de não haver resumo
     */
    static String resumo(LocalDate data) {
        Path arquivo = arquivoDo(data);
        List<String> linhas;
        try {
            linhas = Files.exists(arquivo) ? Files.readAllLines(arquivo, StandardCharsets.UTF_8) : List.of();
        } catch (IOException ex) {
            return "Não foi possível ler " + arquivo + ": " + ex.getMessage();
        }
        Map<String, Long> totais = new HashMap<>();
        long total = 0;
        // Soma a duração (coluna 2) por programa (coluna 4), pulando o cabeçalho (primeira linha, se houver).
        for (String linha : linhas.subList(Math.min(1, linhas.size()), linhas.size())) {
            String[] colunas = linha.split(";", -1);
            if (colunas.length < 5) {
                continue;
            }
            try {
                long segundos = Long.parseLong(colunas[2]);
                totais.merge(colunas[4], segundos, Long::sum);
                total += segundos;
            } catch (NumberFormatException ignorado) {
                // linha corrompida; ignora
            }
        }
        if (total == 0) {
            return "Nenhum registro em " + arquivo;
        }
        StringBuilder texto = new StringBuilder("Tempo por programa em "
                + data.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) + " (" + arquivo + "):\n");
        long totalGeral = total;
        totais.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .forEach(t -> texto.append(String.format("  %-40s %s  %5.1f%%%n",
                        t.getKey(), duracao(t.getValue()), 100.0 * t.getValue() / totalGeral)));
        texto.append(String.format("  %-40s %s%n", "Total", duracao(total)));
        return texto.toString();
    }

    /** Segundos no formato HH:MM:SS. */
    private static String duracao(long segundos) {
        return String.format("%02d:%02d:%02d", segundos / 3600, segundos % 3600 / 60, segundos % 60);
    }

    /** Remove do texto o separador do CSV e quebras de linha, que desalinhariam as colunas. */
    private static String semSeparador(String texto) {
        return texto.replace(';', ',').replace('\r', ' ').replace('\n', ' ');
    }
}
