# Monitor de Atividade

Programa para Windows, em Java puro (JDK 21, sem dependências), que:

- mostra uma janela de alerta e toca um alarme quando o **mouse e o teclado** ficam parados além do limite;
- registra em CSV **quanto tempo cada programa ficou em foco**;
- avisa a cada **30 minutos de navegador** (Chrome ou Edge): "Hora de voltar ao que estava fazendo, foco!";
- **não avisa** inatividade durante chamadas ou reuniões do **Teams** (microfone em uso pelo Teams), e nelas o tempo no navegador **não conta** (ex.: ao apresentar um site);
- **não avisa** com o **computador bloqueado**, apenas registra o tempo como `(computador bloqueado)`.

Fica na área de notificação (perto do relógio). Clique com o botão direito no ícone para ver o resumo do dia, abrir a pasta de registros ou sair.

## Estrutura

```
pom.xml
config/
  configuracao.txt     tempos e mensagens (vai junto com o executável)
scripts/
  empacotar.ps1        compila e gera o MonitorAtividade.exe (com Java embutido)
  instalar.ps1         instala e configura para iniciar junto com o Windows
  desinstalar.ps1      remove a instalação e a inicialização automática
src/main/java/monitoratividade/
  MonitorAtividade.java   ponto de entrada: --resumo, log e instância única
  Monitor.java            laço de monitoramento (a cada 500 ms) e regras dos avisos
  Configuracao.java       lê o configuracao.txt (tempos e mensagens)
  AtividadeSistema.java   lê do Windows: inatividade, programa em foco, Teams, bloqueio
  RegistroFoco.java       grava o CSV diário e gera o resumo
  TempoNavegador.java     conta o tempo ativo no Chrome/Edge
  JanelaAviso.java        janela de alerta personalizada
  Alarme.java             alarme sonoro
  Bandeja.java            ícone na área de notificação
  Programa.java           processo em foco e nome amigável
src/main/resources/monitoratividade/
  atividade-sistema.ps1   script PowerShell auxiliar (Win32 via Add-Type)
  icone.png               ícone da bandeja
src/main/packaging/
  MonitorAtividade.ico    ícone do executável
```

O Java puro não enxerga o teclado nem as janelas de outros programas. Por isso o programa inicia um PowerShell oculto, que roda o script `atividade-sistema.ps1` embutido no jar e encerra junto com ele. Esse script lê só **o horário** da última tecla ou movimento do mouse (`GetLastInputInfo`) e **o nome** do programa em foco. Nenhuma tecla digitada nem título de janela é capturado.

## Requisitos para compilar

- JDK 21+ (inclui o `jpackage`);
- Maven 3.9+.

Quem só usa o executável instalado não precisa ter Java, porque ele já vem com um runtime embutido.

## Rodar sem instalar

```powershell
mvn package
java "-Dmonitoratividade.config=config\configuracao.txt" -jar target\monitor-atividade.jar
```

Sem `-Dmonitoratividade.config`, o programa usa `%USERPROFILE%\MonitorAtividade\configuracao.txt`. Se esse arquivo não existir, ele é criado como cópia do `config\configuracao.txt`, que vai embutido no jar como modelo.

Resumo do dia no terminal:

```powershell
java -jar target\monitor-atividade.jar --resumo
java -jar target\monitor-atividade.jar --resumo 2026-12-18
```

## Configuração

Tempos e mensagens ficam em [config/configuracao.txt](config/configuracao.txt). O `scripts\empacotar.ps1` coloca esse arquivo dentro do executável, em `app\configuracao.txt`. Essa cópia é a **configuração base**.

Se existir um `configuracao.txt` **ao lado do `MonitorAtividade.exe`**, ele é a **configuração local**: as chaves dele sobrescrevem as da base, e as chaves que faltarem continuam vindo da base.

| Onde | Configuração base | Configuração local (opcional) |
|---|---|---|
| executável gerado | `target\dist\MonitorAtividade\app\configuracao.txt` | `target\dist\MonitorAtividade\configuracao.txt` |
| programa instalado | `%LOCALAPPDATA%\Programs\MonitorAtividade\app\configuracao.txt` | `%LOCALAPPDATA%\Programs\MonitorAtividade\configuracao.txt` |

Há duas formas de mudar a configuração:

- **Sem reinstalar:** crie ou edite a configuração local. Pelo ícone na bandeja, **Editar configurações** abre esse arquivo e, se ele não existir, cria-o como cópia da base. A mudança vale em até 5 minutos, sem reiniciar o programa (intervalo definido em `Monitor.VERIFICAR_CONFIGURACAO_MS`), e a instalação não apaga esse arquivo. Para voltar à base, apague-o.
- **Na base:** edite o arquivo do projeto e rode o `instalar.ps1` de novo. Chaves que estiverem na configuração local continuam prevalecendo.

```properties
tempo_inatividade_segundos = 60
titulo_inatividade = Atenção!
mensagem_inatividade = Sem atividade no mouse e no teclado há {segundos} segundos!

tempo_navegador_minutos = 30
titulo_navegador = Muito tempo na internet!
mensagem_navegador = Hora de voltar ao que estava fazendo, foco!
```

- Nas mensagens, `{segundos}` e `{minutos}` são trocados pelo tempo configurado.
- Chaves ausentes, vazias ou com valor inválido usam o padrão. Os problemas são anotados no `monitor.log`.
- O arquivo pode estar em UTF-8 ou em ANSI.

## Instalar para iniciar com o Windows

```powershell
powershell -ExecutionPolicy Bypass -File scripts\instalar.ps1
```

O script:

1. gera o executável (`scripts\empacotar.ps1`);
2. copia o programa para `%LOCALAPPDATA%\Programs\MonitorAtividade` (não precisa de administrador);
3. cria o atalho **Monitor de Atividade** na pasta *Inicializar* do usuário (`shell:startup`);
4. inicia o programa.

O Windows abre esse atalho em todo logon, inclusive depois de reiniciar ou desligar. Cada instalação leva o `config\configuracao.txt` atual do projeto e mantém a configuração local, se houver.

Opções do `instalar.ps1`:

| Parâmetro | Uso |
|---|---|
| `-SemEmpacotar` | reaproveita o `target\dist` já gerado |
| `-SemIniciar` | só instala, sem abrir o programa agora |
| `-JavaHome`, `-Maven` | caminhos do JDK e do `mvn`, se não estiverem no PATH |

Para desinstalar:

```powershell
powershell -ExecutionPolicy Bypass -File scripts\desinstalar.ps1
```

A desinstalação apaga a pasta do programa, incluindo a configuração local.

## Registros

Ficam em `%USERPROFILE%\MonitorAtividade`, e a desinstalação os mantém:

- `atividade-AAAA-MM-DD.csv`: colunas `inicio;fim;duracao_segundos;processo;programa`. Abre direto no Excel. Períodos especiais aparecem como `(inativo)`, `(reunião no Teams)` e `(computador bloqueado)`.
- `monitor.log`: mensagens do executável, que não tem console.
- `monitor.lock`: garante que só uma cópia rode por vez.

Os períodos são gravados em blocos de até 5 minutos. Se o Windows for desligado sem fechar o programa, os últimos minutos podem não ser gravados.

## Outras configurações no código

| Constante | Padrão | Significado |
|---|---|---|
| `Monitor.PAUSA_NAVEGADOR_MS` | 2 min | tempo longe do navegador que zera a contagem |
| `Monitor.REPETIR_ALARME_MS` | 3 s | intervalo de repetição do alarme de inatividade |
| `Monitor.VERIFICAR_CONFIGURACAO_MS` | 5 min | intervalo entre as verificações de mudança na configuração |

Os navegadores monitorados ficam em `TempoNavegador.java` e os nomes amigáveis dos programas em `Programa.java`.
