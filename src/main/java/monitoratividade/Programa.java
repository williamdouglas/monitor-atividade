package monitoratividade;

import java.util.Map;

/**
 * Programa em foco na tela.
 *
 * @param processo  nome do processo, sem ".exe" (ex.: idea64)
 * @param descricao descrição do executável informada pelo Windows (ex.: IntelliJ IDEA); pode ser vazia
 */
record Programa(String processo, String descricao) {

    /** Nomes usados quando o Windows não informa a descrição do executável (ex.: sem permissão de leitura). */
    private static final Map<String, String> NOMES_CONHECIDOS = Map.of(
            "idea64", "IntelliJ IDEA",
            "idea", "IntelliJ IDEA",
            "ms-teams", "Microsoft Teams",
            "Teams", "Microsoft Teams",
            "Code", "Visual Studio Code",
            "chrome", "Google Chrome",
            "msedge", "Microsoft Edge",
            "OUTLOOK", "Microsoft Outlook",
            "explorer", "Explorador de Arquivos",
            "WindowsTerminal", "Windows Terminal");

    /** Nome para exibição: a descrição, um nome conhecido ou, em último caso, o nome do processo. */
    String nome() {
        return descricao.isBlank() ? NOMES_CONHECIDOS.getOrDefault(processo, processo) : descricao;
    }
}
