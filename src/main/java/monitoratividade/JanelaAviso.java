package monitoratividade;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JWindow;
import javax.swing.SwingConstants;
import javax.swing.Timer;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.MouseInfo;
import java.awt.Point;
import java.awt.PointerInfo;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ActionListener;
import java.awt.geom.Area;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;

/**
 * Janela de aviso no padrão visual de alertas do tipo "warning" (ex.: Bootstrap alert-warning, Material Amber):
 * fundo cinza-claro translúcido, borda e ícone em amarelo pastel, texto cinza-escuro para contraste,
 * cantos arredondados e sombra suave. A borda e o ícone pulsam para chamar a atenção.
 *
 * <p>Layout, de cima para baixo: ícone, título, mensagem (centralizada no espaço livre) e botão OK.
 */
final class JanelaAviso extends JWindow {

    private static final Color FUNDO = new Color(0xF5F7F8);
    private static final Color TEXTO_TITULO = new Color(0x37474F);
    private static final Color TEXTO = new Color(0x455A64);
    /** Amarelo pastel do botão, também usado na borda e no ícone. */
    private static final Color AMARELO = new Color(0xFFE08A);
    private static final Color AMARELO_HOVER = new Color(0xFFD54F);
    private static final Color AMARELO_PRESSIONADO = new Color(0xFFC107);
    /** Opacidade do fundo (0 a 255): quanto menor, mais transparente. */
    private static final int OPACIDADE_FUNDO = 180;
    /** Opacidade mínima da borda e do ícone durante o pulso. */
    private static final int OPACIDADE_PULSO_MINIMA = 110;
    /** Largura da sombra em volta do cartão; só existe quando a janela pode ser translúcida. */
    private static final int SOMBRA = 18;
    private static final int ARCO = 40;
    private static final int LARGURA_MINIMA = 720;
    private static final int ALTURA_MINIMA = 440;
    private static final String FONTE = "Segoe UI";

    private final String titulo;
    private final String mensagem;
    private final Timer pulso;
    private long inicioPulso;
    /** Intensidade atual do pulso, de 0 (mais transparente) a 1 (cor cheia). */
    private float intensidade = 1f;

    /**
     * Monta a janela (ainda invisível).
     *
     * @param titulo   texto em destaque abaixo do ícone
     * @param mensagem texto explicativo; quebra linha sozinho se for longo
     */
    JanelaAviso(String titulo, String mensagem) {
        this.titulo = titulo;
        this.mensagem = mensagem;
        setAlwaysOnTop(true);

        GraphicsDevice tela = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice();
        boolean translucida = tela.isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT);
        // Sem translucidez (ex.: área de trabalho remota) o fundo fica opaco e sem sombra.
        Color fundo = translucida ? comOpacidade(FUNDO, OPACIDADE_FUNDO) : FUNDO;
        int margem = translucida ? SOMBRA : 0;
        if (translucida) {
            setBackground(new Color(0, 0, 0, 0));
        }

        setContentPane(criarPainel(fundo, margem));
        pack();
        setSize(Math.max(LARGURA_MINIMA + 2 * margem, getWidth()), Math.max(ALTURA_MINIMA + 2 * margem, getHeight()));
        if (!translucida && tela.isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSPARENT)) {
            // Sem translucidez, arredonda os cantos recortando a própria janela.
            setShape(new RoundRectangle2D.Double(0, 0, getWidth(), getHeight(), ARCO, ARCO));
        }

        // Pulso de 1 ciclo por segundo: o cosseno vai de 1 a -1 e volta; 0,5 + 0,5*cos leva isso para 1..0..1.
        pulso = new Timer(40, e -> {
            double segundos = (System.currentTimeMillis() - inicioPulso) / 1000.0;
            intensidade = (float) (0.5 + 0.5 * Math.cos(2 * Math.PI * segundos));
            repaint();
        });
    }

    /** Mostra a janela no centro da tela em que está o mouse e começa o pulso. */
    void mostrar() {
        centralizar();
        inicioPulso = System.currentTimeMillis();
        pulso.start();
        setVisible(true);
        toFront();
    }

    /** Esconde a janela e para o pulso; ela pode ser mostrada de novo depois. */
    void esconder() {
        pulso.stop();
        setVisible(false);
    }

    /**
     * Indica se esta janela já exibe exatamente este título e esta mensagem.
     *
     * @param titulo   título a comparar
     * @param mensagem mensagem a comparar
     * @return true se os dois forem iguais aos desta janela
     */
    boolean mostraTexto(String titulo, String mensagem) {
        return this.titulo.equals(titulo) && this.mensagem.equals(mensagem);
    }

    /** Posição atual do mouse na tela, ou null se o Windows não informar (ex.: tela bloqueada). */
    static Point posicaoMouse() {
        PointerInfo info = MouseInfo.getPointerInfo();
        return info == null ? null : info.getLocation();
    }

    /**
     * Cria o cartão com o conteúdo da janela.
     *
     * @param fundo  cor de fundo do cartão (pode ser translúcida)
     * @param margem espaço em volta do cartão reservado para a sombra
     */
    private JPanel criarPainel(Color fundo, int margem) {
        JPanel painel = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = suavizado(g);
                int largura = getWidth() - 2 * margem;
                int altura = getHeight() - 2 * margem;
                // Sombra: camadas quase transparentes, cada uma maior que a anterior; somadas, ficam mais escuras
                // perto do cartão e somem nas bordas. O deslocamento de 4 px para baixo imita luz vinda de cima.
                g2.setColor(new Color(0, 0, 0, 4));
                for (int i = margem; i > 0; i--) {
                    g2.fillRoundRect(margem - i, margem - i + 4, largura + 2 * i, altura + 2 * i,
                            ARCO + 2 * i, ARCO + 2 * i);
                }
                g2.setColor(fundo);
                g2.fillRoundRect(margem, margem, largura, altura, ARCO, ARCO);
                g2.setColor(corPulsante());
                g2.setStroke(new BasicStroke(3f));
                g2.drawRoundRect(margem + 1, margem + 1, largura - 3, altura - 3, ARCO, ARCO);
                g2.dispose();
            }
        };
        painel.setOpaque(false);
        painel.setLayout(new BoxLayout(painel, BoxLayout.Y_AXIS));
        painel.setBorder(BorderFactory.createEmptyBorder(24 + margem, 50 + margem, 34 + margem, 50 + margem));

        // Ícone e título no topo, botão na base; as duas "molas" (glue) centralizam a mensagem entre eles.
        painel.add(new IconeAlerta());
        painel.add(Box.createVerticalStrut(10));
        painel.add(rotulo(titulo, new Font(FONTE, Font.BOLD, 40), TEXTO_TITULO));
        painel.add(Box.createVerticalStrut(16));
        painel.add(Box.createVerticalGlue());
        painel.add(rotulo(htmlMensagem(mensagem), new Font(FONTE, Font.PLAIN, 24), TEXTO));
        painel.add(Box.createVerticalGlue());
        painel.add(Box.createVerticalStrut(16));
        painel.add(new BotaoOk(e -> esconder()));
        return painel;
    }

    /** Centraliza na tela em que está o mouse (útil com vários monitores). */
    private void centralizar() {
        Point mouse = posicaoMouse();
        GraphicsConfiguration gc = mouse == null ? null : telaDoPonto(mouse);
        Rectangle area = gc != null ? gc.getBounds()
                : GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setLocation(area.x + (area.width - getWidth()) / 2, area.y + (area.height - getHeight()) / 2);
    }

    /** Monitor que contém o ponto, ou null se nenhum contiver. */
    private static GraphicsConfiguration telaDoPonto(Point ponto) {
        for (GraphicsDevice tela : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
            GraphicsConfiguration gc = tela.getDefaultConfiguration();
            if (gc.getBounds().contains(ponto)) {
                return gc;
            }
        }
        return null;
    }

    /** Amarelo da borda e do ícone com a opacidade do momento do pulso. */
    private Color corPulsante() {
        return comOpacidade(AMARELO, Math.round(OPACIDADE_PULSO_MINIMA + (255 - OPACIDADE_PULSO_MINIMA) * intensidade));
    }

    /** A mesma cor com outra opacidade (0 = invisível, 255 = opaca). */
    private static Color comOpacidade(Color cor, int opacidade) {
        return new Color(cor.getRed(), cor.getGreen(), cor.getBlue(), opacidade);
    }

    /** Mensagem em HTML com largura fixa, para o JLabel quebrar linhas e centralizar o texto. */
    private static String htmlMensagem(String mensagem) {
        String escapada = mensagem.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        return "<html><div style='text-align:center;width:560px'>" + escapada + "</div></html>";
    }

    /** Rótulo centralizado com a fonte e a cor indicadas. */
    private static JLabel rotulo(String texto, Font fonte, Color cor) {
        JLabel rotulo = new JLabel(texto, SwingConstants.CENTER);
        rotulo.setFont(fonte);
        rotulo.setForeground(cor);
        rotulo.setAlignmentX(Component.CENTER_ALIGNMENT);
        return rotulo;
    }

    /** Cópia do contexto gráfico com bordas e textos suavizados (antialiasing); deve ser liberada com dispose. */
    private static Graphics2D suavizado(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        return g2;
    }

    /** Triângulo de alerta desenhado à mão (não depende de fonte com o símbolo ⚠); pulsa junto com a borda. */
    private final class IconeAlerta extends JComponent {

        /** Define o tamanho fixo do ícone. */
        IconeAlerta() {
            Dimension tamanho = new Dimension(96, 84);
            setPreferredSize(tamanho);
            setMaximumSize(tamanho);
            setAlignmentX(Component.CENTER_ALIGNMENT);
        }

        /** Desenha o triângulo com cantos arredondados e o "!" no centro. */
        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = suavizado(g);
            int largura = getWidth();
            int altura = getHeight();
            Path2D triangulo = new Path2D.Double();
            triangulo.moveTo(largura / 2.0, 6);
            triangulo.lineTo(largura - 6, altura - 6);
            triangulo.lineTo(6, altura - 6);
            triangulo.closePath();

            // Os cantos arredondados vêm de um contorno grosso com junções redondas. Preenchimento e contorno
            // são unidos numa só forma: pintados separados, com cor translúcida, a parte sobreposta ficaria
            // mais forte.
            Area forma = new Area(triangulo);
            forma.add(new Area(new BasicStroke(10f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                    .createStrokedShape(triangulo)));
            g2.setColor(corPulsante());
            g2.fill(forma);

            g2.setColor(TEXTO_TITULO);
            g2.setFont(new Font(FONTE, Font.BOLD, 46));
            FontMetrics medidas = g2.getFontMetrics();
            g2.drawString("!", (largura - medidas.stringWidth("!")) / 2, altura - 14);
            g2.dispose();
        }
    }

    /** Botão OK arredondado em amarelo pastel, que escurece ao passar o mouse e ao clicar. */
    private static final class BotaoOk extends JButton {

        /**
         * Cria o botão.
         *
         * @param acao executada no clique
         */
        BotaoOk(ActionListener acao) {
            super("OK");
            addActionListener(acao);
            setFont(new Font(FONTE, Font.BOLD, 20));
            setForeground(TEXTO_TITULO);
            // O fundo e a borda padrão do Swing são desligados; o fundo é pintado em paintComponent.
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            Dimension tamanho = new Dimension(160, 48);
            setPreferredSize(tamanho);
            setMaximumSize(tamanho);
            setAlignmentX(Component.CENTER_ALIGNMENT);
        }

        /** Pinta o fundo arredondado conforme o estado do botão e depois o texto. */
        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = suavizado(g);
            Color cor = getModel().isPressed() ? AMARELO_PRESSIONADO
                    : getModel().isRollover() ? AMARELO_HOVER : AMARELO;
            g2.setColor(cor);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), 24, 24);
            g2.dispose();
            super.paintComponent(g);
        }
    }
}
