package monitoratividade;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import java.awt.Toolkit;

/** Alarme sonoro de dois tons gerado em tempo de execução (não depende de arquivo de áudio). */
final class Alarme {

    private static final float TAXA_AMOSTRAGEM = 44100f;

    private Alarme() {
    }

    /**
     * Toca três vezes a sequência agudo-grave (cerca de 1,5 s). Roda em outra thread para não travar a interface;
     * sem saída de áudio disponível, usa o beep do sistema.
     */
    static void tocar() {
        Thread som = new Thread(() -> {
            AudioFormat formato = new AudioFormat(TAXA_AMOSTRAGEM, 8, 1, true, false);
            try (SourceDataLine linha = AudioSystem.getSourceDataLine(formato)) {
                linha.open(formato);
                linha.start();
                byte[] agudo = tom(880, 250);
                byte[] grave = tom(660, 250);
                for (int i = 0; i < 3; i++) {
                    linha.write(agudo, 0, agudo.length);
                    linha.write(grave, 0, grave.length);
                }
                linha.drain();
            } catch (LineUnavailableException | IllegalArgumentException ex) {
                Toolkit.getDefaultToolkit().beep();
            }
        }, "alarme");
        som.setDaemon(true);
        som.start();
    }

    /**
     * Gera um tom puro em áudio PCM de 8 bits.
     *
     * @param frequenciaHz altura do som (880 Hz = lá agudo)
     * @param duracaoMs    duração do tom
     * @return amostras prontas para {@link SourceDataLine#write}
     */
    private static byte[] tom(int frequenciaHz, int duracaoMs) {
        int amostras = (int) (TAXA_AMOSTRAGEM * duracaoMs / 1000);
        byte[] dados = new byte[amostras];
        // Onda senoidal: a amostra i corresponde ao instante i / taxa; a amplitude 100 (máx. 127 em 8 bits)
        // deixa o volume alto sem distorcer.
        for (int i = 0; i < amostras; i++) {
            dados[i] = (byte) (Math.sin(2 * Math.PI * frequenciaHz * i / TAXA_AMOSTRAGEM) * 100);
        }
        return dados;
    }
}
