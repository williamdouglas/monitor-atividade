package monitoratividade;

import javax.imageio.ImageIO;
import javax.swing.JOptionPane;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import java.awt.AWTException;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Image;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.event.ActionListener;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

/**
 * Ícone na área de notificação do Windows (perto do relógio). O menu dá acesso ao resumo do dia, ao arquivo de
 * configuração, à pasta de registros e à saída do programa; clicar duas vezes no ícone mostra o resumo.
 */
final class Bandeja {

    private static final String TITULO = "Monitor de Atividade";

    private Bandeja() {
    }

    /**
     * Coloca o ícone na área de notificação.
     *
     * @param registro registro de foco usado pelo resumo do dia
     * @param dica     texto exibido ao passar o mouse sobre o ícone
     * @return o ícone criado, ou null se a área de notificação não estiver disponível
     */
    static TrayIcon instalar(RegistroFoco registro, String dica) {
        if (!SystemTray.isSupported()) {
            return null;
        }
        SystemTray bandeja = SystemTray.getSystemTray();
        Image imagem = carregarImagem(bandeja.getTrayIconSize());
        if (imagem == null) {
            return null;
        }

        PopupMenu menu = new PopupMenu();
        menu.add(item("Resumo de hoje", e -> mostrarResumo(registro)));
        menu.add(item("Editar configurações", e -> editarConfiguracoes()));
        menu.add(item("Abrir pasta de registros", e -> abrirPasta()));
        menu.addSeparator();
        // System.exit roda os shutdown hooks: grava o período em andamento e encerra o PowerShell auxiliar.
        menu.add(item("Sair", e -> System.exit(0)));

        TrayIcon icone = new TrayIcon(imagem, dica, menu);
        icone.addActionListener(e -> mostrarResumo(registro));
        try {
            bandeja.add(icone);
            return icone;
        } catch (AWTException ex) {
            System.err.println("Não foi possível exibir o ícone na área de notificação: " + ex.getMessage());
            return null;
        }
    }

    /** Cria um item de menu com o texto e a ação indicados. */
    private static MenuItem item(String texto, ActionListener acao) {
        MenuItem item = new MenuItem(texto);
        item.addActionListener(acao);
        return item;
    }

    /**
     * Abre no Bloco de Notas o arquivo de configuração editável (na instalação, o configuracao.txt da pasta do
     * programa, que não é apagado ao reinstalar). Ao salvar, o monitor aplica as mudanças sozinho.
     */
    private static void editarConfiguracoes() {
        try {
            Path arquivo = Configuracao.arquivoParaEditar();
            new ProcessBuilder("notepad.exe", arquivo.toString()).start();
        } catch (IOException ex) {
            avisarErro("Não foi possível abrir a configuração: " + ex.getMessage());
        }
    }

    /** Mostra numa caixa de diálogo o tempo por programa no dia de hoje, incluindo o período em andamento. */
    private static void mostrarResumo(RegistroFoco registro) {
        registro.salvarParcial();
        JTextArea texto = new JTextArea(RegistroFoco.resumo(LocalDate.now()));
        texto.setEditable(false);
        texto.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        JScrollPane rolagem = new JScrollPane(texto);
        rolagem.setPreferredSize(new Dimension(720, 360));
        JOptionPane.showMessageDialog(null, rolagem, TITULO + " - resumo de hoje", JOptionPane.INFORMATION_MESSAGE);
    }

    /** Abre no Explorer a pasta com os CSVs, o log e a configuração. */
    private static void abrirPasta() {
        try {
            Files.createDirectories(RegistroFoco.PASTA);
            Desktop.getDesktop().open(RegistroFoco.PASTA.toFile());
        } catch (IOException | UnsupportedOperationException ex) {
            avisarErro("Não foi possível abrir " + RegistroFoco.PASTA + ": " + ex.getMessage());
        }
    }

    /** Lê o icone.png embutido no jar no tamanho usado pela área de notificação, ou null se falhar. */
    private static Image carregarImagem(Dimension tamanho) {
        try (InputStream entrada = Bandeja.class.getResourceAsStream("icone.png")) {
            if (entrada == null) {
                return null;
            }
            return ImageIO.read(entrada).getScaledInstance(tamanho.width, tamanho.height, Image.SCALE_SMOOTH);
        } catch (IOException ex) {
            return null;
        }
    }

    /** Mostra uma caixa de diálogo de aviso com a mensagem. */
    private static void avisarErro(String mensagem) {
        JOptionPane.showMessageDialog(null, mensagem, TITULO, JOptionPane.WARNING_MESSAGE);
    }
}
