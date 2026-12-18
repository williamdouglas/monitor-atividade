package monitoratividade;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Tempos e mensagens do programa, lidos de arquivos texto com linhas {@code chave = valor} ({@code #} inicia
 * comentário). Chaves ausentes, vazias ou inválidas usam o valor padrão.
 *
 * <p>Arquivos usados, do menos para o mais prioritário:
 * <ol>
 *   <li>{@link #ARQUIVO}: o indicado pela propriedade {@code monitoratividade.config} (o executável aponta para o
 *       app\configuracao.txt empacotado com ele) ou, sem a propriedade, %USERPROFILE%\MonitorAtividade\configuracao.txt.
 *       Se ele não existir, é criado a partir do config\configuracao.txt do projeto, que vai embutido no jar;</li>
 *   <li>{@link #ARQUIVO_LOCAL}: o indicado pela propriedade {@code monitoratividade.config.local} (o executável
 *       aponta para o configuracao.txt na pasta da instalação). É opcional; se existir, as chaves dele sobrescrevem
 *       as do arquivo anterior. Como a instalação não o apaga, permite mudar a configuração sem reinstalar.</li>
 * </ol>
 *
 * <p>Nas mensagens, {@code {segundos}} e {@code {minutos}} são trocados pelos tempos configurados.
 *
 * @param segundosInatividade tempo sem mexer no mouse e no teclado até o aviso de inatividade
 * @param tituloInatividade   título do aviso de inatividade
 * @param mensagemInatividade mensagem do aviso de inatividade (pode conter {@code {segundos}})
 * @param minutosNavegador    tempo de uso ativo do navegador até o aviso de foco
 * @param tituloNavegador     título do aviso de foco
 * @param mensagemNavegador   mensagem do aviso de foco (pode conter {@code {minutos}})
 */
record Configuracao(int segundosInatividade, String tituloInatividade, String mensagemInatividade,
                    int minutosNavegador, String tituloNavegador, String mensagemNavegador) {

    /** Arquivo de configuração base (ver a descrição da classe). */
    static final Path ARQUIVO = localizar();

    /** Arquivo opcional cujas chaves sobrescrevem as do {@link #ARQUIVO}; null se não configurado. */
    static final Path ARQUIVO_LOCAL = caminhoDaPropriedade("monitoratividade.config.local");

    /** Recurso no jar copiado de config\configuracao.txt (ver pom.xml); modelo para criar o arquivo. */
    private static final String MODELO = "configuracao.txt";

    /** Valores usados quando a chave falta no arquivo ou é inválida. */
    private static final Configuracao PADRAO = new Configuracao(
            60, "Atenção!", "Sem atividade no mouse e no teclado há {segundos} segundos!",
            30, "Muito tempo na internet!", "Hora de voltar ao que estava fazendo, foco!");

    /** Resolve o caminho do arquivo base: propriedade {@code monitoratividade.config} ou a pasta do usuário. */
    private static Path localizar() {
        Path caminho = caminhoDaPropriedade("monitoratividade.config");
        return caminho != null ? caminho : RegistroFoco.PASTA.resolve("configuracao.txt");
    }

    /** Caminho absoluto informado na propriedade de sistema, ou null se ela não estiver definida. */
    private static Path caminhoDaPropriedade(String propriedade) {
        String caminho = System.getProperty(propriedade, "").strip();
        return caminho.isEmpty() ? null : Path.of(caminho).toAbsolutePath().normalize();
    }

    /**
     * Lê a configuração: o arquivo base (criado a partir do modelo se não existir) e, por cima, o arquivo local, se
     * existir. Em caso de erro de leitura, usa os padrões.
     */
    static Configuracao carregar() {
        try {
            criarSeNaoExistir();
            String texto = lerTexto(ARQUIVO);
            if (localExiste()) {
                // Lido depois, o texto do arquivo local sobrescreve as chaves repetidas (ver interpretar).
                texto += "\n" + lerTexto(ARQUIVO_LOCAL);
            }
            return interpretar(texto);
        } catch (IOException ex) {
            System.err.println("Não foi possível ler a configuração (" + ex.getMessage() + "); usando os valores padrão.");
            return PADRAO;
        }
    }

    /**
     * Cria o arquivo base com o conteúdo do modelo embutido no jar, se ele ainda não existir.
     *
     * @throws IOException se o modelo faltar no jar ou o arquivo não puder ser criado
     */
    static void criarSeNaoExistir() throws IOException {
        if (Files.exists(ARQUIVO)) {
            return;
        }
        try (InputStream modelo = Configuracao.class.getResourceAsStream(MODELO)) {
            if (modelo == null) {
                throw new IOException("modelo " + MODELO + " não encontrado no jar");
            }
            Files.createDirectories(ARQUIVO.getParent());
            Files.copy(modelo, ARQUIVO);
        }
    }

    /**
     * Arquivo que o usuário deve editar. Com arquivo local configurado, é ele (criado como cópia do arquivo base,
     * se ainda não existir), para a edição sobreviver a uma reinstalação; senão, é o arquivo base.
     *
     * @return arquivo pronto para edição
     * @throws IOException se o arquivo não puder ser criado
     */
    static Path arquivoParaEditar() throws IOException {
        criarSeNaoExistir();
        if (ARQUIVO_LOCAL == null) {
            return ARQUIVO;
        }
        if (!localExiste()) {
            Files.createDirectories(ARQUIVO_LOCAL.getParent());
            Files.copy(ARQUIVO, ARQUIVO_LOCAL);
        }
        return ARQUIVO_LOCAL;
    }

    /** Descrição dos arquivos em uso, para o log. */
    static String origem() {
        return localExiste() ? ARQUIVO + " sobrescrito por " + ARQUIVO_LOCAL : ARQUIVO.toString();
    }

    /**
     * Identifica o estado atual dos arquivos (data de alteração de cada um, ou "-" se não existir). Se o valor
     * mudar, algum arquivo foi editado, criado ou apagado e a configuração deve ser relida.
     */
    static String versao() {
        return dataDeAlteracao(ARQUIVO) + "|" + (ARQUIVO_LOCAL == null ? "-" : dataDeAlteracao(ARQUIVO_LOCAL));
    }

    /** Data de alteração do arquivo como texto, ou "-" se ele não existir. */
    private static String dataDeAlteracao(Path arquivo) {
        try {
            return Files.getLastModifiedTime(arquivo).toString();
        } catch (IOException ex) {
            return "-";
        }
    }

    /** Indica se o arquivo local está configurado e existe. */
    private static boolean localExiste() {
        return ARQUIVO_LOCAL != null && Files.isRegularFile(ARQUIVO_LOCAL);
    }

    /**
     * Converte o texto do arquivo em configuração, completando com os padrões o que faltar.
     *
     * @param texto conteúdo do arquivo, com linhas {@code chave = valor}
     * @return configuração resultante
     */
    static Configuracao interpretar(String texto) {
        Map<String, String> valores = new HashMap<>();
        for (String linha : texto.split("\\R")) {
            String limpa = linha.strip();
            int igual = limpa.indexOf('=');
            if (limpa.startsWith("#") || igual < 0) {
                continue;
            }
            valores.put(limpa.substring(0, igual).strip().toLowerCase(), limpa.substring(igual + 1).strip());
        }
        return new Configuracao(
                inteiro(valores, "tempo_inatividade_segundos", PADRAO.segundosInatividade()),
                texto(valores, "titulo_inatividade", PADRAO.tituloInatividade()),
                texto(valores, "mensagem_inatividade", PADRAO.mensagemInatividade()),
                inteiro(valores, "tempo_navegador_minutos", PADRAO.minutosNavegador()),
                texto(valores, "titulo_navegador", PADRAO.tituloNavegador()),
                texto(valores, "mensagem_navegador", PADRAO.mensagemNavegador()));
    }

    /** Limite de inatividade em milissegundos. */
    long limiteInatividadeMs() {
        return segundosInatividade * 1000L;
    }

    /** Limite de uso do navegador em milissegundos. */
    long limiteNavegadorMs() {
        return minutosNavegador * 60_000L;
    }

    /** Mensagem de inatividade com os marcadores já substituídos. */
    String mensagemInatividadeFinal() {
        return substituirMarcadores(mensagemInatividade);
    }

    /** Mensagem do navegador com os marcadores já substituídos. */
    String mensagemNavegadorFinal() {
        return substituirMarcadores(mensagemNavegador);
    }

    /** Troca {@code {segundos}} e {@code {minutos}} pelos tempos configurados. */
    private String substituirMarcadores(String mensagem) {
        return mensagem.replace("{segundos}", String.valueOf(segundosInatividade))
                .replace("{minutos}", String.valueOf(minutosNavegador));
    }

    /**
     * Lê o arquivo como UTF-8 (com ou sem BOM) e, se não for UTF-8 válido, como ANSI (windows-1252), que é como
     * editores antigos salvam.
     */
    private static String lerTexto(Path arquivo) throws IOException {
        byte[] bytes = Files.readAllBytes(arquivo);
        String texto;
        try {
            // O decodificador padrão troca bytes inválidos por '?'; este falha, para tentar o ANSI.
            texto = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException ex) {
            texto = new String(bytes, Charset.forName("windows-1252"));
        }
        return texto.startsWith("\uFEFF") ? texto.substring(1) : texto;
    }

    /** Número inteiro positivo da chave; se ausente ou inválido, retorna o padrão (e anota no log se inválido). */
    private static int inteiro(Map<String, String> valores, String chave, int padrao) {
        String valor = valores.get(chave);
        if (valor == null || valor.isEmpty()) {
            return padrao;
        }
        try {
            int numero = Integer.parseInt(valor);
            if (numero > 0) {
                return numero;
            }
        } catch (NumberFormatException ignorado) {
            // tratado no aviso abaixo
        }
        System.err.println("Valor inválido para " + chave + " na configuração: '" + valor + "'; usando " + padrao + ".");
        return padrao;
    }

    /** Texto da chave; se ausente ou vazio, retorna o padrão. */
    private static String texto(Map<String, String> valores, String chave, String padrao) {
        String valor = valores.get(chave);
        return valor == null || valor.isEmpty() ? padrao : valor;
    }
}
