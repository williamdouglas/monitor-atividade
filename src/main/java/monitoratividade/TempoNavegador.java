package monitoratividade;

import java.util.Set;

/**
 * Soma o tempo de uso ativo do navegador (Chrome ou Edge em foco, sem inatividade) e avisa a cada vez que a
 * soma atinge um novo múltiplo do limite. Ficar longe do navegador por um tempo (pausa) zera a contagem.
 */
final class TempoNavegador {

    /** Processos considerados navegador (nome sem ".exe", em minúsculas). */
    static final Set<String> PROCESSOS = Set.of("chrome", "msedge");
    /** Evita somar de uma vez o tempo em que o computador ficou suspenso ou o laço atrasou. */
    private static final long SALTO_MAXIMO_MS = 5_000;

    private final long limiteMs;
    private final long pausaMs;
    private long acumuladoMs;
    private long proximoAvisoMs;
    /** Momento da chamada anterior; -1 antes da primeira. */
    private long ultimaChamada = -1;
    /** Desde quando o usuário está longe do navegador; -1 enquanto estiver nele. */
    private long foraDesde = -1;

    /**
     * Cria o contador zerado.
     *
     * @param limiteMs tempo de uso ativo do navegador entre um aviso e outro
     * @param pausaMs  tempo longe do navegador que zera a contagem
     */
    TempoNavegador(long limiteMs, long pausaMs) {
        this.limiteMs = limiteMs;
        this.pausaMs = pausaMs;
        this.proximoAvisoMs = limiteMs;
    }

    /**
     * Soma o tempo desde a chamada anterior se o navegador estiver em foco e em uso.
     *
     * @param emFoco programa em foco, ou null se desconhecido
     * @param ativo  false quando o tempo não deve contar: usuário inativo ou em reunião do Teams
     * @param agora  momento atual em milissegundos
     * @return true quando é hora de avisar
     */
    boolean atualizar(Programa emFoco, boolean ativo, long agora) {
        // Tempo desde a chamada anterior, limitado a 0..SALTO_MAXIMO_MS (relógio ajustado ou suspensão).
        long decorrido = ultimaChamada < 0 ? 0 : Math.min(Math.max(agora - ultimaChamada, 0), SALTO_MAXIMO_MS);
        ultimaChamada = agora;
        if (ativo && emFoco != null && PROCESSOS.contains(emFoco.processo().toLowerCase())) {
            foraDesde = -1;
            acumuladoMs += decorrido;
            if (acumuladoMs >= proximoAvisoMs) {
                proximoAvisoMs += limiteMs;
                return true;
            }
            return false;
        }
        if (foraDesde < 0) {
            foraDesde = agora;
        } else if (agora - foraDesde >= pausaMs) {
            // Pausa longa o bastante: recomeça a contagem do zero.
            acumuladoMs = 0;
            proximoAvisoMs = limiteMs;
        }
        return false;
    }
}
