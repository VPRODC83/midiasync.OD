# midiasync.OD

App Android, de código aberto, que libera espaço no celular apagando fotos e vídeos antigos **somente depois de confirmar que existe uma cópia idêntica no OneDrive**. Ele mantém no aparelho as mídias recentes (por padrão, os últimos 90 dias) e avisa quando chegar a hora da próxima limpeza.

> ⚠️ **Este app apaga arquivos do seu celular.** Leia as seções [Riscos](#5-riscos) e [Como usar com segurança](#9-como-usar-com-segurança) antes da primeira limpeza. Software livre, fornecido **sem nenhuma garantia** (veja a [licença](LICENSE)).

---

## Sumário

1. [Para quem é](#1-para-quem-é)
2. [O que o app faz](#2-o-que-o-app-faz)
3. [O que o app NÃO faz](#3-o-que-o-app-não-faz)
4. [Como a verificação funciona](#4-como-a-verificação-funciona)
5. [Riscos](#5-riscos)
6. [Requisitos](#6-requisitos)
7. [Instalação](#7-instalação)
8. [Configuração da conta Microsoft](#8-configuração-da-conta-microsoft)
9. [Como usar com segurança](#9-como-usar-com-segurança)
10. [Configurações do app](#10-configurações-do-app)
11. [Privacidade e permissões](#11-privacidade-e-permissões)
12. [Perguntas frequentes e problemas](#12-perguntas-frequentes-e-problemas)
13. [Para desenvolvedores](#13-para-desenvolvedores)

---

## 1. Para quem é

Para quem:

- usa o **backup da câmera do app OneDrive** no Android (as fotos e vídeos vão automaticamente para a pasta "Álbum da Câmera" / *Camera Roll* do OneDrive);
- tem mais espaço no OneDrive do que no celular e recebe avisos de falta de espaço;
- quer apagar do celular o que é antigo, mas **só com a certeza** de que está salvo na nuvem.

O recurso nativo "Liberar espaço" do app OneDrive apaga as cópias locais do que já foi enviado, mas não permite manter um período recente no aparelho nem mostra uma conferência arquivo por arquivo. O midiasync.OD faz as duas coisas.

## 2. O que o app faz

| Capacidade | Detalhes |
|---|---|
| **Conecta à sua conta Microsoft** | Login no site oficial da Microsoft, pelo navegador (OAuth 2.0 com PKCE). O app nunca vê sua senha. Funciona com contas pessoais (Outlook/Hotmail/Live, Microsoft 365 Personal/Family) e, se configurado, com contas corporativas/escolares. |
| **Lê a lista de arquivos do OneDrive** | Percorre a pasta escolhida (padrão: "Álbum da Câmera"), incluindo todas as subpastas (ex.: organização por ano/mês), e obtém de cada arquivo o tamanho e o *QuickXorHash* que o próprio OneDrive calcula no servidor. |
| **Lê as mídias do celular** | Usa o índice oficial de mídias do Android (MediaStore). Considera apenas as pastas que você marcar (padrão: `DCIM/Camera/`) e apenas as mídias **mais antigas que N dias** (padrão: 90), pela data de captura. |
| **Confere cada mídia pelo conteúdo** | Calcula o QuickXorHash de cada arquivo local e procura no OneDrive um arquivo com **o mesmo hash e o mesmo tamanho**. Nome, pasta e data **não importam**: uma foto renomeada, movida ou com outra data no OneDrive é reconhecida. |
| **Comparação byte a byte (padrão)** | Além do hash, baixa o arquivo correspondente do OneDrive e compara **todos os bytes** com o do celular. Só confirma se forem idênticos. O download é usado apenas para comparar: nada é gravado no celular. |
| **Mostra o resultado antes de qualquer exclusão** | Quantas mídias foram confirmadas (e quanto espaço liberam) e a lista das que **não** foram confirmadas, com o motivo (não encontrada, conteúdo diferente, erro). |
| **Remove com dupla confirmação** | Uma confirmação no app e outra no **diálogo do próprio Android**. Por padrão, as mídias vão para a **lixeira do Android** (recuperáveis por cerca de 30 dias). Também é possível escolher exclusão definitiva. |
| **Validade de 24 horas** | Uma confirmação vale por 24 horas. Antes de remover, o app confere de novo, item por item, se a confirmação ainda é válida e se o arquivo não foi alterado (tamanho e data de modificação). |
| **Análise em segundo plano e retomável** | A análise continua se você sair do app (com notificação de progresso). Se for interrompida, o que já foi confirmado nas últimas 24 h é reaproveitado na próxima. |
| **Lembrete periódico** | Após cada limpeza, agenda um aviso para daqui a N dias (padrão: 90): *"Chegou a hora de limpar suas mídias novamente. Deseja analisar?"*. Tocar no aviso abre o app e inicia a **análise** (que só lê; nada é apagado sem você confirmar). |
| **Configurável para qualquer pessoa** | Nenhum dado pessoal vem embutido. Cada pessoa entra com a própria conta. O identificador do registro do app na Microsoft (Client ID) pode vir embutido na compilação ou ser informado na tela de Configurações. |

## 3. O que o app NÃO faz

- **Não apaga, move, renomeia nem altera nada no OneDrive.** Ele pede apenas a permissão *Files.Read* (somente leitura). Mesmo com um defeito no código, a Microsoft não aceitaria uma alteração com essa permissão.
- **Não faz backup.** Ele não envia fotos para o OneDrive. O envio continua sendo do app OneDrive (backup da câmera). O midiasync.OD apenas confere o que já foi enviado.
- **Não roda sozinho.** A análise só começa quando você toca em "Analisar" (no app ou no lembrete). A remoção só acontece depois das duas confirmações.
- **Não envia dados para nenhum servidor além da Microsoft.** Não há servidor próprio, anúncios nem telemetria.
- **Não mexe em arquivos fora das pastas que você marcou**, nem em documentos, áudios ou outros tipos de arquivo (só imagens e vídeos indexados pelo Android).

## 4. Como a verificação funciona

Para cada mídia local mais antiga que N dias, nas pastas escolhidas:

1. **Leitura completa do arquivo local** e cálculo do QuickXorHash (mesmo algoritmo do OneDrive; a implementação foi testada contra a do rclone). Se a quantidade de bytes lida for diferente do tamanho registrado pelo Android, o resultado é **erro** e a mídia é mantida.
2. **Busca no OneDrive** por arquivos com o **mesmo tamanho e o mesmo hash**.
3. **Modo byte a byte (padrão):** cada candidato é baixado e comparado byte a byte. Se nenhum for idêntico, a mídia é mantida (*conteúdo diferente*). Falha de rede = **erro**, e a mídia é mantida.
   **Modo hash:** encontrar o mesmo hash e o mesmo tamanho já basta. Não baixa nada e é muito mais rápido. A chance de dois arquivos diferentes coincidirem nas duas coisas é desprezível, mas o QuickXorHash não é um hash criptográfico, então não é uma garantia matemática.
4. **Antes de remover**, o app recarrega o estado atual de cada mídia e só inclui as que: foram confirmadas há **no máximo 24 horas**, ainda existem e **não mudaram** (mesmo tamanho e mesma data de modificação).
5. A remoção é feita pelo Android (`MediaStore.createTrashRequest` ou `createDeleteRequest`), que mostra o próprio diálogo de confirmação. O app não tem permissão para apagar mídias sem esse diálogo.

**Regra geral:** qualquer dúvida (erro de leitura, rede, arquivo alterado, confirmação vencida) faz a mídia **ficar no celular**. O app pode deixar de apagar algo que poderia; ele foi desenhado para nunca apagar algo que não deveria.

## 5. Riscos

Leia com atenção. Entender estes pontos é o que torna o uso seguro.

### 5.1 O OneDrive passa a ser a única cópia
Depois da limpeza, as mídias antigas existem **apenas no OneDrive**. Qualquer coisa que afete a sua conta afeta essas fotos:
- **Conta invadida** (senha vazada, golpe): o invasor pode apagar seus arquivos ou criptografá-los (ransomware).
- **Exclusão acidental no OneDrive**: o backup da câmera é **só de ida**. Apagar no celular não apaga na nuvem, mas apagar na nuvem também não traz a foto de volta para o celular. A lixeira do OneDrive guarda itens apagados por um período limitado.
- **Fim da assinatura**: se a assinatura do Microsoft 365 acabar e você ficar acima do limite gratuito, a conta pode ser congelada e, depois de um tempo, os arquivos podem ser apagados pela Microsoft. Consulte as regras atuais da Microsoft.
- **Bloqueio ou encerramento da conta** pela Microsoft (por exemplo, por violação de termos ou longo período sem uso).

**Mitigação:** ative a verificação em duas etapas na conta Microsoft, mantenha a assinatura em dia e considere ter uma segunda cópia (HD externo ou outro serviço) das fotos mais importantes.

### 5.2 Remoção definitiva não tem volta no celular
No modo "Excluir definitivamente", o Android apaga o arquivo na hora. No modo **lixeira (padrão)**, ele fica recuperável por cerca de 30 dias, mas o espaço **só é liberado quando a lixeira esvaziar** (automaticamente, após esse prazo, ou manualmente pelo app de arquivos/galeria).

### 5.3 Defeitos de software
O app tem testes automatizados para as regras de comparação e para o cálculo do hash. Mesmo assim, é um software novo, **não testado em todos os aparelhos e versões do Android**, e fornecido sem garantia. Fabricantes podem ter comportamentos próprios (galerias com lixeira própria, cartões de memória, pastas ocultas). Por isso a recomendação de começar com cuidado (seção 9).

### 5.4 Confusão de contas ou pastas
Se você conectar uma conta diferente da usada no backup, ou apontar para a pasta errada do OneDrive, o resultado será "não encontrada" (nada é apagado). O risco aqui é só de não liberar espaço, mas **confira a conta exibida no app**.

### 5.5 Consumo de dados e bateria
No modo byte a byte, a análise baixa o mesmo volume que pretende apagar (na primeira limpeza, podem ser centenas de GB). Por padrão o app só analisa no Wi‑Fi. A análise também consome bateria. Prefira deixar o celular carregando.

### 5.6 Limites do Android para tarefas longas
No Android 15 ou mais novo, o sistema limita tarefas de sincronização em segundo plano (cerca de 6 horas por dia). Se a análise parar, toque em "Analisar agora" de novo: o que já foi confirmado nas últimas 24 h é reaproveitado.

### 5.7 Acesso parcial às fotos
No Android 14 ou mais novo, se você permitir acesso apenas a "fotos selecionadas", o app só enxerga essas. Isso não causa exclusões indevidas, mas a limpeza fica incompleta. O app mostra um aviso nesse caso.

### 5.8 Tokens de acesso no celular
O token de acesso à sua conta fica no celular, criptografado com uma chave do Android Keystore e fora de qualquer backup. Quem tiver controle total do seu celular desbloqueado poderia usá-lo para **ler** seu OneDrive. Use bloqueio de tela. Para revogar, toque em "Desconectar" no app ou remova o acesso em <https://account.live.com/consent/Manage> (contas pessoais).

### 5.9 App instalado de fora da Play Store
O APK é distribuído pelo GitHub. Instale **apenas** a partir das [Releases oficiais deste repositório](../../releases) e confira o SHA-256 publicado junto. Um APK modificado por terceiros poderia fazer qualquer coisa.

## 6. Requisitos

- Android **11 ou mais novo**.
- App **OneDrive** com **backup da câmera** ligado (inclua vídeos, se quiser que eles também sejam conferidos).
- Uma conta Microsoft com o backup das fotos.
- Um **Client ID** de registro do app na Microsoft (veja a seção 8). Se você baixou uma versão que já vem com ele, não precisa fazer nada.

## 7. Instalação

1. Abra a página de [Releases](../../releases) deste repositório no celular e baixe o arquivo `midiasync-od.apk`.
2. (Recomendado) Confira o SHA-256 do arquivo com o valor publicado em `midiasync-od.apk.sha256`.
3. Toque no arquivo baixado. O Android vai pedir para permitir instalação de "fontes desconhecidas" para o navegador ou gerenciador de arquivos. Permita só para essa instalação.
4. Abra o app, leia o aviso inicial e toque em **"Entendi os riscos"**.
5. Conceda acesso a **todas** as fotos e vídeos e permita notificações.

## 8. Configuração da conta Microsoft

O app precisa de um **Client ID**: o identificador público de um registro de aplicativo na plataforma de identidade da Microsoft (Microsoft Entra). Ele **não é segredo** e não dá acesso a nada sozinho. Cada pessoa continua entrando com a própria conta e autorizando o acesso.

### Opção A — a versão que você instalou já tem um Client ID
Basta tocar em **"Entrar com a Microsoft"**. A Microsoft vai mostrar quais permissões o app pede (ler seus arquivos, ver seu perfil básico, manter o acesso). Confira e aceite. Pode aparecer que o editor do app "não é verificado": isso é normal para apps independentes.

### Opção B — registrar o seu próprio Client ID (para quem compila, ou se a versão não tiver um)

> Desde 2024 a Microsoft não permite mais registrar apps só com uma conta pessoal fora de um diretório. É preciso um **locatário (tenant) do Microsoft Entra**, que pode ser gratuito (por exemplo, o criado junto com uma conta gratuita do Azure ou um locatário de desenvolvedor). O registro feito nesse locatário pode ser usado por **contas pessoais** normalmente.

1. Acesse <https://entra.microsoft.com> → **Aplicativos** → **Registros de aplicativo** → **Novo registro**.
2. **Nome:** `midiasync.OD` (ou outro de sua escolha).
3. **Tipos de conta com suporte:** *Contas em qualquer diretório organizacional e contas pessoais da Microsoft*.
4. **URI de redirecionamento:** plataforma **Cliente público/nativo (celular e desktop)**, valor exatamente:
   ```
   app.midiasync.od://auth
   ```
5. Clique em **Registrar** e copie o **ID do aplicativo (cliente)**.
6. Em **Permissões de API** → **Adicionar** → **Microsoft Graph** → **Permissões delegadas**, adicione: `Files.Read`, `User.Read` e `offline_access`. **Não** adicione permissões de escrita (`Files.ReadWrite…`).
7. **Não** crie segredo de cliente nem certificado: o app é um cliente público e usa PKCE.
8. No app, vá em **Configurações → Conta**, cole o Client ID e toque em **"Entrar com a Microsoft"**.
   - Para usar só contas pessoais, preencha "Tipo de conta" com `consumers`. O padrão `common` aceita pessoais e corporativas.

## 9. Como usar com segurança

### Antes da primeira limpeza
1. **Confira o backup no app OneDrive:** em *Eu → Configurações → Backup da câmera*, veja se está ligado, se a conta é a correta, se *Incluir vídeos* está ativo e se não há envios pendentes.
2. **Confira o espaço do OneDrive:** a conta não pode estar cheia, senão novos envios param.
3. **Proteja a conta Microsoft:** ative a verificação em duas etapas e confirme e-mail/telefone de recuperação.
4. **(Fortemente recomendado) Tenha uma segunda cópia** das fotos mais importantes antes da primeira grande limpeza, por exemplo copiando a pasta DCIM para um computador ou HD externo.
5. **Mantenha os padrões seguros:** verificação **byte a byte**, remoção para a **lixeira**, **só no Wi‑Fi**.

### Primeira limpeza, em etapas
6. **Comece pequeno:** em Configurações, use um prazo maior (por exemplo, **365 dias**) para que só as mídias mais antigas entrem na primeira rodada.
7. Toque em **Analisar agora**, com o celular no Wi‑Fi e, de preferência, carregando. Acompanhe pela notificação.
8. **Revise o resultado** na aba *Detalhes*:
   - Em "Confirmadas", escolha **algumas mídias** e confira se elas abrem no OneDrive (app ou <https://onedrive.live.com>), no caminho indicado.
   - Em "Serão mantidas", veja os motivos. *Não encontrada* geralmente indica que o backup não enviou aquele arquivo ou que a pasta configurada está errada.
9. Toque em **Mover para a lixeira**, leia a confirmação do app e confirme no diálogo do Android.
10. **Use o celular normalmente por alguns dias.** Se tudo estiver certo, esvazie a lixeira (pelo app de arquivos ou pela galeria) para liberar o espaço, ou espere o esvaziamento automático em cerca de 30 dias.
11. Quando estiver confiante, reduza o prazo para **90 dias** e repita.

### Nas limpezas seguintes
12. Quando aparecer *"Chegou a hora de limpar suas mídias novamente. Deseja analisar?"*, toque no aviso: a análise começa sozinha e **não apaga nada**.
13. Revise o resultado e confirme a remoção. Se passarem **mais de 24 horas** entre a análise e a remoção, o app pede uma nova análise.

### Nunca
- Nunca apague as fotos **no OneDrive** achando que elas continuam no celular (depois da limpeza, não continuam).
- Nunca instale o APK de fontes que não sejam as Releases deste repositório.
- Nunca informe sua senha da Microsoft fora da página oficial de login da Microsoft.

## 10. Configurações do app

| Configuração | Padrão | Para que serve |
|---|---|---|
| Client ID | vazio (usa o embutido, se houver) | Identificador do registro do app na Microsoft (seção 8). |
| Tipo de conta | `common` | `common` = pessoais e corporativas; `consumers` = só pessoais; ou o ID de um locatário específico. |
| Manter os últimos N dias | 90 | Mídias mais novas que isso nunca são analisadas nem removidas. |
| Pasta no OneDrive | vazio = Álbum da Câmera | `/` analisa o OneDrive inteiro (mais lento, útil se o backup foi para outro lugar). Também aceita um caminho, ex.: `/Imagens/Celular`. |
| Pastas do celular | `DCIM/Camera/` | Marque também `Pictures/Screenshots/`, WhatsApp etc. **somente se** o backup do OneDrive envia essas pastas. |
| Nível de verificação | Byte a byte | *Hash* é mais rápido e não baixa nada. *Byte a byte* dá certeza absoluta. |
| Analisar só no Wi‑Fi | Ligado | Evita consumir o plano de dados. |
| Como remover | Lixeira | Lixeira = recuperável por cerca de 30 dias. Definitivo = libera espaço na hora. |
| Lembrete | Ligado, 90 dias | Aviso após N dias da última limpeza. |

## 11. Privacidade e permissões

- **Para onde vão os dados:** apenas entre o seu celular e os servidores da Microsoft (login e OneDrive). Não existe servidor do projeto.
- **O que fica no celular:** o token de acesso (criptografado), as configurações e o resultado da última análise (lista de mídias e status), tudo no armazenamento privado do app e **excluído do backup do Android**. "Desconectar" apaga o token e o resultado.
- **Permissões do Android:**
  - *Fotos e vídeos*: para ler e conferir as mídias.
  - *Notificações*: progresso, resultado e lembrete.
  - *Internet / estado da rede*: falar com a Microsoft e respeitar a opção "só Wi‑Fi".
  - *Serviço em primeiro plano (sincronização de dados)*: manter a análise rodando ao sair do app.
- **Permissões na Microsoft:** `Files.Read` (ler arquivos), `User.Read` (mostrar nome/e-mail da conta conectada) e `offline_access` (renovar o acesso sem novo login).

## 12. Perguntas frequentes e problemas

**Tudo aparece como "não encontrada".** Confira se a conta exibida é a do backup e se a pasta do OneDrive está correta. Teste com `/` (OneDrive inteiro).

**Algumas fotos aparecem como "conteúdo diferente".** Existe no OneDrive um arquivo com o mesmo tamanho e hash, mas bytes diferentes (muito raro), ou o arquivo foi editado no celular depois do envio. Elas são mantidas. Se quiser removê-las, verifique manualmente.

**Editei uma foto antiga no celular.** Ela passa a ter outro conteúdo e só será confirmada depois que o backup enviar a versão editada.

**A análise parou no meio.** Veja a seção 5.6. Toque em "Analisar agora" de novo para continuar.

**Apaguei e me arrependi.** No modo lixeira, restaure pela lixeira do app de arquivos ou da galeria em até cerca de 30 dias. Em qualquer modo, as mídias continuam no OneDrive e podem ser baixadas de lá.

**Como deixo de receber o lembrete?** Configurações → Lembrete → desligar.

**Como removo o acesso do app à minha conta?** Toque em "Desconectar" no app e, para revogar no servidor, acesse <https://account.live.com/consent/Manage> (contas pessoais) ou <https://myapps.microsoft.com> (contas corporativas).

## 13. Para desenvolvedores

**Estrutura**

```
app/src/main/java/app/midiasync/od/
  core/      QuickXorHash, Verifier (regras de comparação), ResultStore (validade de 24 h) — sem dependência de Android
  auth/      AuthManager (AppAuth, OAuth 2.0 + PKCE), SecureStore (Android Keystore)
  graph/     GraphClient (Microsoft Graph, somente leitura)
  media/     LocalMedia (MediaStore)
  work/      AnalysisWorker (análise em primeiro plano), ReminderWorker (lembrete)
  ui/        Telas em Jetpack Compose
app/src/test/  Testes unitários (hash comparado ao rclone; regras do verificador; validade)
```

**Compilar**

```bash
# Client ID opcional, embutido na compilação (não é segredo):
echo "midiasync.clientId=00000000-0000-0000-0000-000000000000" >> local.properties
# ou: export MIDIASYNC_CLIENT_ID=...

./gradlew testDebugUnitTest   # testes
./gradlew assembleDebug       # APK em app/build/outputs/apk/debug/
```

Requer JDK 17+ e Android SDK 35.

**CI (GitHub Actions):** `.github/workflows/build.yml` roda os testes e gera o APK em cada push. Ao enviar uma tag `v*` (ex.: `v1.0.0`), publica uma Release com o APK e o SHA-256.

Configurações do repositório (Settings → Secrets and variables → Actions):

| Nome | Tipo | Uso |
|---|---|---|
| `MIDIASYNC_CLIENT_ID` | Variable | Client ID embutido nas versões publicadas (opcional). |
| `MIDIASYNC_KEYSTORE_B64` | Secret | Keystore de assinatura em Base64 (opcional, recomendado). |
| `MIDIASYNC_KEYSTORE_PASSWORD`, `MIDIASYNC_KEY_ALIAS`, `MIDIASYNC_KEY_PASSWORD` | Secret | Senhas e alias da keystore. |

Sem keystore, a CI publica um APK assinado com uma chave de depuração temporária. Nesse caso, uma nova versão **não instala por cima** da anterior (é preciso desinstalar antes, o que apaga as configurações do app). Para distribuir atualizações, configure uma keystore fixa.

**Princípios que qualquer mudança deve manter**
1. Acesso ao OneDrive **somente leitura** (`Files.Read`).
2. Na dúvida, **não apagar**: qualquer erro resulta em "manter".
3. Remoção sempre pelo diálogo do Android, nunca silenciosa.
4. Nenhum dado pessoal ou segredo no repositório.

## Licença

[MIT](LICENSE). Sem garantia de qualquer tipo.
