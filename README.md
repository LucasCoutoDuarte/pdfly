<p align="center">
  <img src="imagens/logo.svg" width="128" alt="Símbolo do PDFly: um documento vermelho com páginas abertas">
</p>

<h1 align="center">PDFly</h1>

<p align="center">
  Ferramentas de PDF para Android que funcionam sem internet.<br>
  Digitalize, junte, divida, comprima, assine, tarje e converta documentos no próprio celular.
</p>

<p align="center">
  <a href="https://github.com/LucasCoutoDuarte/pdfly/raw/main/PDFly-0.1.2-arm64.apk"><b>Baixar o APK 0.1.2 (17,5 MB)</b></a>
</p>

<p align="center">
  <img src="imagens/inicio-claro.png" width="200" alt="Tela inicial no tema claro, com a busca e as ferramentas agrupadas">
  <img src="imagens/inicio-escuro.png" width="200" alt="Tela inicial no tema escuro, com fundo preto">
  <img src="imagens/digitalizar-bordas.png" width="200" alt="Ajuste das bordas de uma página digitalizada">
  <img src="imagens/organizar.png" width="200" alt="Organização das páginas de um PDF em miniaturas">
</p>

## Índice

- [O que é](#o-que-é)
- [Download e requisitos](#download-e-requisitos)
- [Como instalar](#como-instalar)
- [Primeiros passos](#primeiros-passos)
- [Digitalizador](#digitalizador)
- [Ferramentas de PDF](#ferramentas-de-pdf)
- [Fluxos](#fluxos)
- [Leitor](#leitor)
- [Arquivos e Lixeira](#arquivos-e-lixeira)
- [Integração com o Android](#integração-com-o-android)
- [Aparência e acessibilidade](#aparência-e-acessibilidade)
- [Privacidade e permissões](#privacidade-e-permissões)
- [Limitações conhecidas](#limitações-conhecidas)
- [Perguntas frequentes](#perguntas-frequentes)
- [O que vem depois](#o-que-vem-depois)
- [Detalhes técnicos](#detalhes-técnicos)
- [Estrutura do código](#estrutura-do-código)
- [Compilar o projeto](#compilar-o-projeto)
- [Testes](#testes)
- [Problemas e sugestões](#problemas-e-sugestões)
- [Licenças](#licenças)

## O que é

O PDFly reúne 23 ferramentas de PDF, um digitalizador, um leitor e um gerenciador de arquivos em um só aplicativo.

- **Funciona sem internet.** O app nem pede a permissão de internet ao Android, então não tem como enviar seus documentos pela rede.
- **Não tem conta, anúncios nem rastreamento.** Você instala e usa.
- **É leve.** O APK tem 17,5 MB, já com o reconhecimento de texto incluído.
- **Não altera o original.** Cada ferramenta gera um arquivo novo.
- **Está em português do Brasil e em inglês.** O idioma acompanha o do Android.

> [!NOTE]
> Esta é uma versão inicial (0.1.2). Guarde uma cópia dos documentos importantes fora do app e leia as [limitações conhecidas](#limitações-conhecidas).

## Download e requisitos

| | |
|---|---|
| **Arquivo** | [`PDFly-0.1.2-arm64.apk`](https://github.com/LucasCoutoDuarte/pdfly/raw/main/PDFly-0.1.2-arm64.apk) |
| **Versão** | 0.1.2 (código 3) |
| **Tamanho** | 17,5 MB |
| **Android** | 8.0 (API 26) ou mais novo |
| **Processador** | ARM de 64 bits (arm64-v8a), usado na grande maioria dos celulares atuais |
| **Identificador** | `app.pdfly` |
| **SHA-256** | `4fc5ada5518942e3c08f938d15ebd2879f22bb02222bd7ba53f64135a7c7724f` |

Prefere gerar o seu próprio APK? Veja [Compilar o projeto](#compilar-o-projeto).

### Conferir o arquivo (opcional)

Compare o resultado do comando com o SHA-256 da tabela. Se for diferente, o download veio incompleto ou o arquivo foi alterado.

Windows (PowerShell):

```powershell
Get-FileHash .\PDFly-0.1.2-arm64.apk -Algorithm SHA256
```

Linux:

```bash
sha256sum PDFly-0.1.2-arm64.apk
```

macOS:

```bash
shasum -a 256 PDFly-0.1.2-arm64.apk
```

## Como instalar

### Pelo celular

1. Abra esta página no celular e toque em [Baixar o APK](https://github.com/LucasCoutoDuarte/pdfly/raw/main/PDFly-0.1.2-arm64.apk).
2. Abra o arquivo baixado pela notificação ou pelo app de arquivos.
3. Se o Android avisar que a instalação dessa fonte não é permitida, toque em **Configurações**, libere o navegador ou o app de arquivos que você usou e volte.
4. Toque em **Instalar**.

Os nomes dos botões variam um pouco conforme a marca do celular. O Play Protect pode mostrar um aviso, porque o app não veio da Play Store. Depois de instalar, você pode retirar a permissão dada no passo 3.

### Pelo computador

Com a depuração USB ligada e o [adb](https://developer.android.com/tools/adb) instalado:

```bash
adb install -r PDFly-0.1.2-arm64.apk
```

### Atualizar

Instale o APK novo por cima do antigo. Seus arquivos são mantidos.

> [!WARNING]
> **Desinstalar o app apaga os documentos guardados nele.** Antes disso, use **Salvar cópia em…** ou **Compartilhar** para levar os arquivos a outro lugar.
>
> Esta versão usa uma assinatura de teste. Quando houver uma versão com a assinatura definitiva, será preciso desinstalar esta antes de instalar a nova.

## Primeiros passos

1. No **Início**, toque em uma ferramenta ou procure pelo nome na busca. A busca ignora acentos.
2. Escolha um ou mais arquivos. Se um PDF tiver senha, o app pede para você digitá-la.
3. Ajuste as opções e toque em **Criar PDF** ou **Exportar**.
4. Acompanhe o progresso. Você pode sair do app: o trabalho continua, com uma notificação que também permite cancelar.
5. No fim, abra, compartilhe ou encontre o resultado em **Arquivos**.

Para deixar uma ferramenta à mão, abra-a e toque no alfinete. Ela passa a aparecer em **Fixadas**, no Início.

## Digitalizador

<p align="center">
  <img src="imagens/digitalizar-bordas.png" width="220" alt="Cantos da página ajustados com o dedo">
  <img src="imagens/digitalizar-aparencia.png" width="220" alt="Escolha do filtro, do brilho e do contraste">
</p>

Toque em **Digitalizar** no Início. Você pode usar a câmera ou fotos que já estão no celular.

| Modo | Para que serve |
|---|---|
| **Documento** | Folhas, contratos e recibos, uma página por foto. |
| **Identidade** | Frente e verso juntos na mesma página. |
| **Cartão** | Cartões, um por página. |
| **Livro** | Uma foto do livro aberto vira duas páginas. |
| **Quadro branco** | Quadros de aula e de reunião. |

Depois de capturar, toque em uma página para ajustá-la:

- **Bordas:** o app detecta a folha e endireita a perspectiva. Arraste os cantos para corrigir, detecte de novo ou use a foto inteira.
- **Aparência:** filtros Original, Cor limpa, Cinza e Preto e branco, com brilho e contraste. A mesma aparência pode valer para todas as páginas.
- **Limpeza:** pinte sobre manchas e dedos para cobri-los com a cor do papel.
- **Páginas:** gire, mude a ordem ou exclua.

A opção **Tornar o texto pesquisável** reconhece o texto no próprio celular. Digitalizações não terminadas ficam em **Digitalizações recentes**, para você continuar depois.

## Ferramentas de PDF

### Juntar e separar

| Ferramenta | O que faz |
|---|---|
| **Unir** | Junta dois ou mais PDFs em um só, na ordem escolhida. |
| **Dividir** | Separa o PDF de seis formas: cada página, intervalos (`1-3, 5`), tamanho máximo em MB, marcadores, texto encontrado na página ou cada página ao meio. |
| **Intercalar** | Recoloca em ordem frentes e versos digitalizados em arquivos separados, mesmo que os versos estejam de trás para a frente. |
| **Organizar** | Move, gira, duplica e remove páginas em miniaturas. |
| **Fluxo** | Executa várias ferramentas em sequência. Veja [Fluxos](#fluxos). |

### Converter e reduzir

| Ferramenta | O que faz |
|---|---|
| **Comprimir** | Reduz as imagens do PDF em três níveis (Leve, Média e Forte) ou até um tamanho máximo em MB. O texto continua sendo texto. |
| **Imagens em PDF** | Transforma JPG, PNG, WebP e HEIC em PDF, uma imagem por página. Aceita página do tamanho da imagem, A4, Carta, Ofício ou Legal, com margem branca opcional. |
| **Tornar pesquisável** | Reconhece o texto de páginas digitalizadas (OCR) e o coloca, invisível, sobre a imagem. Páginas que já têm texto ficam como estão. |
| **PDF em JPEG** | Gera uma imagem para cada página, em 150 dpi. |
| **PDF em Word** | Gera um DOCX com o texto editável, sem o layout e as imagens originais. |
| **PDF em ZIP** | Reúne vários PDFs em um pacote. |

### Preencher e marcar

| Ferramenta | O que faz |
|---|---|
| **Preencher e assinar** | Escreve texto na página e coloca sua assinatura, feita com o dedo. A assinatura fica guardada no app para a próxima vez. |
| **Marca d’água** | Coloca um texto em todas as páginas, na diagonal ou na horizontal, com a intensidade que você escolher. |
| **Numerar páginas** | Numera o rodapé à esquerda, no centro ou à direita, no formato `1` ou `1 de 9`, a partir de qualquer número. |
| **Metadados** | Preenche título, autor, assunto e palavras-chave. |

### Ajustar páginas

| Ferramenta | O que faz |
|---|---|
| **Girar** | Gira o PDF inteiro ou só algumas páginas. |
| **Recortar** | Corta as margens automaticamente ou pela área que você marcar. |
| **Redimensionar** | Leva todas as páginas para A4, Carta, Ofício ou Legal, em retrato ou paisagem. |
| **Espelhar** | Inverte as páginas na horizontal, na vertical ou nas duas direções. |
| **Páginas por folha** | Coloca 2, 4, 6, 9 ou 16 páginas em cada folha, com linhas de separação opcionais. |

### Proteger

| Ferramenta | O que faz |
|---|---|
| **Proteger com senha** | Exige uma senha para abrir o PDF, com criptografia AES de 256 bits. |
| **Remover senha** | Salva uma cópia sem senha. É preciso saber a senha atual. |
| **Tarjar** | Cobre dados com tarja preta. As páginas marcadas viram imagens, e o texto que estava embaixo deixa de existir no arquivo novo. |

<p align="center">
  <img src="imagens/comprimir.png" width="200" alt="Níveis de compressão">
  <img src="imagens/assinar.png" width="200" alt="Texto e assinatura colocados na página">
  <img src="imagens/tarjar.png" width="200" alt="Tarjas pretas sobre partes da página">
</p>

> [!IMPORTANT]
> - Não há como recuperar uma senha esquecida.
> - **Recortar** só esconde as margens. O conteúdo cortado continua dentro do arquivo. Para eliminar dados, use **Tarjar**.
> - Depois de tarjar, confira o resultado antes de enviar. O nome do arquivo e os dados das outras páginas não mudam.
> - A assinatura feita com o dedo é uma imagem. Ela não é uma assinatura digital com certificado.

## Fluxos

Um fluxo encadeia ferramentas e entrega só o resultado final. Um exemplo para enviar documentos por e-mail:

1. **Unir** os arquivos.
2. **Tornar pesquisável**.
3. **Numerar páginas**.
4. **Comprimir** até 5 MB.

Dá para mudar a ordem das etapas e ajustar as opções de cada uma. Exportar para JPEG, Word ou ZIP só pode ser a última etapa. Organizar, preencher e tarjar ficam de fora, porque dependem de ver a página. Nesta versão, o fluxo não fica salvo para reutilizar.

## Leitor

<p align="center">
  <img src="imagens/leitor.png" width="220" alt="Leitor com as páginas em rolagem contínua">
</p>

- Rolagem contínua, com o número da página atual.
- Zoom de até 5 vezes com dois dedos, com a página redesenhada para continuar nítida.
- Abertura de PDFs com senha.
- Impressão pelo serviço do Android e compartilhamento.
- **Usar em uma ferramenta**, para trabalhar no documento aberto.
- **Salvar no PDFly**, quando o PDF veio de outro app.

## Arquivos e Lixeira

<p align="center">
  <img src="imagens/arquivos.png" width="220" alt="Lista de pastas e documentos">
</p>

Em **Arquivos** ficam os documentos que você cria e os PDFs que importa. Você pode criar pastas, buscar pelo nome, renomear, mover, compartilhar e salvar uma cópia em outro lugar do celular.

O que você apaga vai para a **Lixeira**, com opção de desfazer na hora ou restaurar depois. Em **Ajustes**, escolha por quanto tempo guardar: 7, 30 ou 90 dias, ou sem limite. A limpeza é feita uma vez por dia.

## Integração com o Android

- **Abrir com:** o PDFly aparece como opção para abrir PDFs.
- **Compartilhar:** envie PDFs ou imagens de outros apps. Com PDFs, você escolhe entre ler e usar uma ferramenta. Imagens vão direto para **Imagens em PDF**.
- **Atalhos:** mantenha o dedo no ícone para abrir Digitalizar, Unir, Comprimir ou Imagens em PDF.
- **Ícone temático:** no Android 13 ou mais novo, o ícone pode seguir as cores do sistema.

## Aparência e acessibilidade

- Temas claro, escuro (com fundo preto) e do sistema.
- Cores do papel de parede, opcionais, no Android 12 ou mais novo.
- Telas que se adaptam a celulares, tablets e dobráveis, em pé ou deitados.
- Descrições dos botões e das páginas para leitores de tela, como o TalkBack.
- Suporte a letras grandes.
- As animações param quando estão desligadas no Android.

## Privacidade e permissões

Todo o processamento acontece no celular. Seus documentos ficam na área privada do app, que os outros apps não acessam. Um arquivo só sai dali quando você compartilha, imprime ou salva uma cópia. Nesse momento, vale a política do app ou serviço que o recebe.

| Permissão | Por que o app pede |
|---|---|
| **Câmera** | Para digitalizar. Só é pedida quando você abre o digitalizador, e dá para usar fotos do celular em vez dela. |
| **Notificações** | Para mostrar o progresso e o botão de cancelar. |
| **Serviço em primeiro plano** | Para terminar trabalhos longos quando você sai do app. |
| **Manter o processador ativo** e **iniciar com o sistema** | Usadas pelo agendador do Android para concluir trabalhos e limpar a Lixeira. |

O app **não** pede internet, localização, contatos nem acesso geral aos seus arquivos. Você escolhe cada arquivo pelo seletor do Android.

O backup automático do Android está desligado para o PDFly, para que seus documentos não sejam copiados para a nuvem sem você saber. Por isso, eles também não passam sozinhos para um celular novo.

Senhas digitadas para abrir ou proteger um PDF não são gravadas pelo app. Se o Android encerrar o app durante um trabalho com senha, será preciso começar de novo.

## Limitações conhecidas

- **Versão inicial.** Os testes automáticos passam, mas câmera, reconhecimento de texto, impressão e HEIC ainda foram pouco usados em aparelhos reais e podem variar entre marcas.
- **Só ARM de 64 bits.** O APK publicado não instala em celulares de 32 bits.
- **HEIC** depende do suporte do celular.
- **Reconhecimento de texto:** funciona com o alfabeto latino, que inclui o português. Letra de mão e fotos tremidas costumam falhar.
- **PDF em Word** leva só o texto. Tabelas, colunas e imagens não são mantidas.
- **Comprimir** age nas imagens. Um PDF só com texto diminui pouco. Se o tamanho pedido for impossível, o app avisa e entrega o menor que conseguiu.
- **Formulários:** você pode escrever sobre a página, mas os campos interativos do PDF ainda não são preenchidos.
- **Busca:** encontra pelo nome do arquivo, não pelo conteúdo.
- **Ordem dos arquivos e das páginas** é mudada por botões, ainda sem arrastar.

## Perguntas frequentes

**“App não instalado.” O que faço?**
Confira se o Android é 8.0 ou mais novo, se o processador é ARM de 64 bits e se há espaço livre. Se já existe um PDFly com outra assinatura, salve seus arquivos fora do app, desinstale-o e tente de novo.

**Onde estão meus arquivos?**
Na aba **Arquivos** do PDFly. Eles não aparecem no gerenciador do celular. Para levá-los para fora, abra o menu do arquivo e use **Salvar cópia em…**.

**Preciso de internet para reconhecer texto?**
Não. O modelo já vem no APK.

**O arquivo original é alterado?**
Não. O resultado é sempre um arquivo novo.

**Esqueci a senha de um PDF. O app consegue abrir?**
Não. **Remover senha** só funciona com a senha atual.

**A tarja pode ser removida depois?**
Não no arquivo gerado, porque a página vira uma imagem com a tarja já pintada. O original continua com os dados, então cuide de qual dos dois você envia.

## O que vem depois

Nada desta lista está na versão 0.1.2. A ordem pode mudar.

**Leitura e conversão**
- Texto, Markdown e páginas da web em PDF.
- PDF em TXT, Markdown, PNG e PDF/A, e extração de imagens.
- Anotações: destaque, sublinhado, notas, carimbos e desenho livre.
- Preenchimento de formulários interativos.
- Modos de leitura noturno e sépia, sumário clicável, marcadores e leitura em voz alta.
- Ordenar arrastando.

**Trabalho avançado**
- Fluxos salvos.
- Marca d’água com imagem, cabeçalhos, rodapés e numeração Bates.
- Comparação de PDFs.
- Tarja automática de CPF, CNPJ, e-mail, telefone e cartão.
- Assinatura digital com certificado A1 (ICP-Brasil).
- Permissões de PDF e cofre com biometria.

**Organização**
- Favoritos, etiquetas e busca no conteúdo dos documentos.
- Backup em pasta externa ou WebDAV e sincronização com o Google Drive, ambos opcionais.
- Recursos de IA opcionais, desligados por padrão.

Os recursos que dependem de rede vão exigir a permissão de internet, que hoje o app não tem. A ideia é que continuem opcionais.

## Detalhes técnicos

| | |
|---|---|
| **Linguagem e interface** | Kotlin, Jetpack Compose e Material 3 |
| **Arquitetura** | Módulos separados para domínio, PDF, dados, visão e telas, com MVVM e `StateFlow` |
| **Android** | mínimo API 26, alvo API 36 |
| **PDF** | PDFBox-Android para editar e o renderizador do Android para mostrar as páginas |
| **Reconhecimento de texto** | ML Kit com o modelo incluído no APK e o envio de estatísticas removido |
| **Câmera** | CameraX |
| **Detecção de bordas** | Algoritmo próprio em Kotlin, sem OpenCV |
| **Trabalho em segundo plano** | WorkManager |
| **Dados locais** | Room e DataStore |
| **Injeção de dependências** | Hilt |
| **Fontes** | Figtree na interface e Noto Sans nos PDFs |

A edição de PDFs usa arquivos temporários em disco para poupar memória. Os resultados só entram em **Arquivos** quando ficam prontos, então cancelar não deixa documentos pela metade.

## Estrutura do código

```text
pdfly/
├── app/                  Atividade principal, navegação, atalhos, ícone e testes de tela
├── core/
│   ├── model/            Tipos comuns: opções de cada ferramenta, papéis, erros
│   ├── domain/           Casos de uso, intervalos de páginas e execução de fluxos
│   ├── pdf/              Implementação de cada ferramenta de PDF
│   ├── vision/           Detecção de bordas, filtros do digitalizador e OCR
│   ├── data/             Documentos, Lixeira e preferências
│   ├── work/             Trabalho em segundo plano e notificações
│   └── designsystem/     Tema, logo, desenhos das ferramentas e textos traduzidos
├── feature/
│   ├── home/             Início, Arquivos, Lixeira e Ajustes
│   ├── tools/            Tela das ferramentas e editores visuais
│   ├── viewer/           Leitor
│   └── scanner/          Digitalizador
├── gradle/               Versões das bibliotecas e Gradle Wrapper
├── imagens/              Imagens desta página
└── licencas/             Licenças das fontes
```

O caminho de um trabalho é este:

1. A tela monta uma `ToolSpec`, que descreve a ferramenta e as opções.
2. `Jobs` coloca o trabalho na fila do WorkManager.
3. `ToolWorker` chama `RunWorkflowUseCase`, que executa uma ou mais etapas.
4. Cada etapa é uma `ToolOperation`, com uma implementação por ferramenta.
5. `DocumentStore` guarda o resultado em **Arquivos**.

Para criar uma ferramenta, acrescente a `ToolSpec`, a `ToolOperation` e o registro em `PdfModule.kt`. Depois, inclua o item em `Tools.kt`, com o desenho, os textos nos dois idiomas e as opções em `Options.kt`.

## Compilar o projeto

### O que é preciso

- JDK 17 ou mais novo. O que vem com o Android Studio serve.
- Android SDK com a plataforma 36.
- Internet na primeira compilação, para baixar as bibliotecas.

### Pelo Android Studio

1. Clone o repositório.
2. Abra a pasta e espere a sincronização do Gradle.
3. Escolha o módulo `app` e execute em um celular ou emulador.

### Pelo terminal

```bash
git clone https://github.com/LucasCoutoDuarte/pdfly.git
cd pdfly
```

Informe onde está o Android SDK, pela variável `ANDROID_HOME` ou por um arquivo `local.properties` na raiz:

```properties
sdk.dir=/caminho/para/Android/Sdk
```

Gere os APKs:

```bash
./gradlew :app:assembleRelease
```

No Windows, use `.\gradlew.bat` no lugar de `./gradlew`. O resultado fica em `app/build/outputs/apk/release/`, com um APK para cada tipo de processador: `arm64-v8a`, `armeabi-v7a` e `x86_64`.

> [!NOTE]
> A versão de lançamento é assinada com a chave de depuração do computador que compila. Um APK gerado por você tem outra assinatura e não instala por cima do APK publicado aqui. Para distribuir o app, crie sua própria chave e mantenha-a fora do repositório.

## Testes

```bash
./gradlew testDebugUnitTest test
./gradlew :app:lintDebug
```

Os testes rodam no computador, sem celular, com Robolectric nas partes que usam o Android. A versão 0.1.2 passou em 81:

| Módulo | Testes | O que cobrem |
|---|---:|---|
| `app` | 31 | Telas nos dois temas, em tablet e com letras grandes, contraste, ícone e arquivos recebidos de outros apps |
| `core:pdf` | 28 | Ferramentas de PDF, senhas e a remoção real do texto tarjado |
| `core:vision` | 8 | Detecção de bordas e tratamento das digitalizações |
| `core:domain` | 6 | Intervalos de páginas e fluxos |
| `core:data` | 5 | Arquivos e Lixeira |
| `core:work` | 3 | Execução em segundo plano |

As capturas desta página foram geradas pelos testes, com documentos fictícios. Ao rodar os testes do `app`, elas são recriadas em `app/build/screens/`.

## Problemas e sugestões

Abra uma [issue](https://github.com/LucasCoutoDuarte/pdfly/issues) e conte:

- o modelo do celular e a versão do Android;
- a versão do PDFly, que aparece no fim dos **Ajustes**;
- a ferramenta usada e as opções escolhidas;
- o que você esperava e o que aconteceu.

**Não anexe documentos com dados pessoais.** As issues são públicas. Se precisar de um exemplo, use um arquivo fictício.

## Licenças

O código do PDFly ainda não tem uma licença de uso definida. Ele está aberto para leitura, mas copiar, modificar ou redistribuir depende de autorização do autor.

As fontes [Figtree](licencas/Figtree-OFL.txt) e [Noto Sans](licencas/NotoSans-OFL.txt) usam a SIL Open Font License. As demais bibliotecas seguem as licenças dos seus autores.

---

Projeto de [@LucasCoutoDuarte](https://github.com/LucasCoutoDuarte).
