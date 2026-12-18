package monitoratividade;

import javax.swing.Timer;
import java.awt.Point;
import java.awt.TrayIcon;

/**
 * Laço principal do programa: a cada {@value #INTERVALO_MS} ms lê a atividade do usuário, registra o programa em
 * foco e decide quando mostrar os avisos.
 *
 * <p>Regras:
 * <ul>
 *   <li>inatividade além do limite configurado mostra o aviso e repete o alarme até haver atividade;</li>
 *   <li>durante reunião do Teams ou com o computador bloqueado não há aviso de inatividade;</li>
 *   <li>durante reunião do Teams o tempo no navegador não é contado (ex.: ao apresentar um site);</li>
 *   <li>cada período configurado de uso ativo do navegador mostra o aviso de foco;</li>
 *   <li>mudanças no arquivo de configuração são aplicadas sem reiniciar.</li>
 * </ul>
 * Tudo roda na thread do Swing (via {@link Timer}), então os campos não precisam de sincronização.
 */
final class Monitor {

    private static final int INTERVALO_MS = 500;
    private static final int REPETIR_ALARME_MS = 3000;
    /** Intervalo entre as verificações de mudança nos arquivos de configuração. */
    private static final long VERIFICAR_CONFIGURACAO_MS = 5 * 60_000L;
    /** Ficar este tempo longe do navegador (em outro programa ou inativo) zera a contagem. */
    private static final long PAUSA_NAVEGADOR_MS = 2 * 60_000L;

    private final AtividadeSistema sistema;
    private final RegistroFoco registro = new RegistroFoco();
    private final TrayIcon icone;

    private Configuracao config;
    /** Estado dos arquivos de configuração na última leitura (ver {@link Configuracao#versao()}). */
    private String versaoConfig;
    private JanelaAviso avisoInatividade;
    private JanelaAviso avisoNavegador;
    private TempoNavegador navegador;

    private Point ultimaPosicaoMouse = JanelaAviso.posicaoMouse();
    private long ultimaAtividade = System.currentTimeMillis();
    /** Momento do último alarme de inatividade; 0 quando não há inatividade em andamento. */
    private long ultimoAlarme;
    /** Momento da última verificação dos arquivos de configuração. */
    private long ultimaVerificacaoConfig = System.currentTimeMillis();

    /** Carrega a configuração, inicia a leitura do Windows e coloca o ícone na área de notificação. */
    Monitor() {
        // Carrega (criando o arquivo, se faltar) e só depois guarda a versão, para a criação não contar como edição.
        aplicarConfiguracao(Configuracao.carregar());
        versaoConfig = Configuracao.versao();
        sistema = AtividadeSistema.iniciar(INTERVALO_MS);
        Runtime.getRuntime().addShutdownHook(new Thread(registro::encerrar));
        icone = Bandeja.instalar(registro, dica());
    }

    /** Começa as verificações periódicas e informa no log o que está sendo monitorado. */
    void iniciar() {
        new Timer(INTERVALO_MS, e -> verificar()).start();

        System.out.println("Monitorando " + (sistema.disponivel() ? "mouse e teclado" : "apenas o mouse")
                + ". Para sair, use o ícone na área de notificação ou Ctrl+C no terminal.");
        System.out.println("Configuração (" + Configuracao.origem() + "): " + config);
        if (sistema.disponivel()) {
            System.out.println("Registrando programas em foco em: " + RegistroFoco.PASTA);
        }
    }

    /** Um ciclo do monitoramento: atualiza o estado, registra o foco e mostra os avisos necessários. */
    private void verificar() {
        long agora = System.currentTimeMillis();
        if (agora - ultimaVerificacaoConfig >= VERIFICAR_CONFIGURACAO_MS) {
            ultimaVerificacaoConfig = agora;
            recarregarConfiguracaoSeMudou();
        }

        boolean bloqueado = sistema.computadorBloqueado();
        atualizarUltimaAtividade(agora, bloqueado);
        boolean inativo = agora - ultimaAtividade >= config.limiteInatividadeMs();
        boolean emReuniao = sistema.emReuniaoTeams();
        Programa emFoco = bloqueado ? null : sistema.programaEmFoco();

        registrarFoco(emFoco, bloqueado, inativo, emReuniao, agora);

        // Navegador usado durante reunião do Teams (ex.: apresentando um site) é trabalho da reunião: não conta.
        if (navegador.atualizar(emFoco, !inativo && !emReuniao, agora)) {
            avisoNavegador.mostrar();
            Alarme.tocar();
        }

        // Em reunião do Teams é normal não mexer no mouse e no teclado, e com o computador bloqueado
        // ninguém veria o aviso: nesses casos a inatividade não é avisada.
        avisarInatividade(inativo && !emReuniao && !bloqueado, agora);
    }

    /**
     * Atualiza o momento da última atividade a partir do mouse (Java) e do teclado e mouse em qualquer programa
     * (Windows).
     */
    private void atualizarUltimaAtividade(long agora, boolean bloqueado) {
        Point mouse = JanelaAviso.posicaoMouse();
        if (mouse != null && !mouse.equals(ultimaPosicaoMouse)) {
            ultimaPosicaoMouse = mouse;
            ultimaAtividade = agora;
        }
        long inativoMs = sistema.msDesdeUltimaEntrada();
        if (inativoMs >= 0) {
            ultimaAtividade = Math.max(ultimaAtividade, agora - inativoMs);
        }
        if (bloqueado) {
            // Desbloquear conta como atividade (ex.: Windows Hello não gera tecla nem movimento do mouse).
            ultimaAtividade = agora;
        }
    }

    /** Registra no CSV o que o usuário está fazendo agora: programa em foco, inatividade, reunião ou bloqueio. */
    private void registrarFoco(Programa emFoco, boolean bloqueado, boolean inativo, boolean emReuniao, long agora) {
        if (bloqueado) {
            registro.atualizar(RegistroFoco.BLOQUEADO, agora, agora);
        } else if (emFoco == null) {
            // Sem leitura do Windows: fecha o período em andamento em vez de atribuí-lo a um programa.
            registro.encerrar();
        } else if (inativo) {
            // A inatividade começou na última atividade, não no momento em que foi detectada.
            registro.atualizar(emReuniao ? RegistroFoco.REUNIAO_TEAMS : RegistroFoco.INATIVO, ultimaAtividade, agora);
        } else {
            registro.atualizar(emFoco, agora, agora);
        }
    }

    /**
     * Mostra o aviso de inatividade e repete o alarme a cada {@value #REPETIR_ALARME_MS} ms. Atividade só silencia
     * o alarme; a janela continua aberta até o clique em OK.
     */
    private void avisarInatividade(boolean alertar, long agora) {
        if (!alertar) {
            ultimoAlarme = 0;
            return;
        }
        if (!avisoInatividade.isVisible()) {
            avisoInatividade.mostrar();
        }
        if (agora - ultimoAlarme >= REPETIR_ALARME_MS) {
            ultimoAlarme = agora;
            Alarme.tocar();
        }
    }

    /** Relê a configuração se algum dos arquivos foi editado, criado ou apagado desde a última leitura. */
    private void recarregarConfiguracaoSeMudou() {
        String versao = Configuracao.versao();
        if (versao.equals(versaoConfig)) {
            return;
        }
        versaoConfig = versao;
        aplicarConfiguracao(Configuracao.carregar());
        ultimoAlarme = 0;
        if (icone != null) {
            icone.setToolTip(dica());
        }
        System.out.println(MonitorAtividade.agoraFormatado() + " Configuração recarregada (" + Configuracao.origem()
                + "): " + config);
    }

    /**
     * Passa a usar a configuração informada. Janelas e contagem do navegador só são refeitas se o que elas usam
     * mudou, para não perder um aviso aberto nem o tempo já somado no navegador.
     */
    private void aplicarConfiguracao(Configuracao nova) {
        Configuracao antiga = config;
        config = nova;
        avisoInatividade = janelaCom(avisoInatividade, nova.tituloInatividade(), nova.mensagemInatividadeFinal());
        avisoNavegador = janelaCom(avisoNavegador, nova.tituloNavegador(), nova.mensagemNavegadorFinal());
        if (antiga == null || antiga.minutosNavegador() != nova.minutosNavegador()) {
            navegador = new TempoNavegador(nova.limiteNavegadorMs(), PAUSA_NAVEGADOR_MS);
        }
    }

    /** Devolve a janela atual se ela já mostra o texto pedido; senão descarta-a e cria outra. */
    private static JanelaAviso janelaCom(JanelaAviso atual, String titulo, String mensagem) {
        if (atual != null && atual.mostraTexto(titulo, mensagem)) {
            return atual;
        }
        if (atual != null) {
            atual.esconder();
            atual.dispose();
        }
        return new JanelaAviso(titulo, mensagem);
    }

    /** Texto exibido ao passar o mouse sobre o ícone na área de notificação. */
    private String dica() {
        return "Monitor de Atividade\nInatividade: " + config.segundosInatividade() + "s | navegador: "
                + config.minutosNavegador() + " min" + (sistema.disponivel() ? "" : " (só mouse)");
    }
}
