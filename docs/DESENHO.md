# Furinar para Android: desenho

Data: 2026-12-31. Estado: **aprovado em 2026-12-31**. Mudanças depois da aprovação estão na seção 11.

Marcas usadas aqui: **[pedido]** é requisito do autor do Furinar; **[escolhido]** foi escolhido entre alternativas; **[minha decisão]** é proposta aberta a correção.

## 1. Para que serve

Uma opção gratuita e bonita de player no celular, para o Furinar chegar a mais gente **[pedido]**. A referência de experiência é o Symfonium, que o autor usa; a identidade e as melhores funções vêm do Furinar de desktop.

Não pode faltar **[pedido]**:

- ouvir música bem;
- biblioteca organizada;
- tela que se adapta à capa;
- letras;
- música do celular e de servidor Subsonic/Navidrome;
- vídeo, inclusive com letra por cima, como no desktop.

### Deu certo se **[minha decisão]**

- O usuário consegue passar uma semana usando só o Furinar no celular, sem voltar ao Symfonium.
- Uma pessoa que nunca viu o app instala, dá a permissão e está ouvindo uma música do próprio celular em menos de um minuto, sem criar conta.
- Dá para reconhecer o Furinar por um print.

### Fracassou mesmo funcionando se **[minha decisão]**

- a música para sozinha em segundo plano;
- virar uma tela de configurações infinita;
- tiver anúncio, rastreador ou conta obrigatória;
- parecer um site ou um app de computador espremido.

## 2. Caminhos considerados

| Caminho | A favor | Contra |
|---|---|---|
| **1. Nativo: Kotlin, Compose e Media3** (**[escolhido]**) | Segundo plano, tela de bloqueio, fone, vídeo e Android Auto já resolvidos; publicação simples | Letras, Subsonic e scrobble reescritos |
| 2. Telas em Kotlin, miolo em Rust | Uma correção vale para os dois apps | Duas linguagens, build por processador; só ~4 mil de 31 mil linhas serviriam, e parte mudaria |
| 3. O mesmo app em Slint | Uma base só | Telas feitas para mouse; vídeo depende do ffmpeg do sistema; a documentação do Slint para Android não trata de vídeo nem de segundo plano |

A lógica portada do desktop usa os **testes do desktop como gabarito**: os casos de `lrc.rs`, `subsonic.rs`, `transicao.rs`, `track.rs` e `capa.rs` viram testes em Kotlin com as mesmas entradas e saídas.

## 3. As telas

Imagens em `telas/`; o código delas em `mockups/telas.html`.

### 3.1 Player: "palco e água" **[escolhido]**

`1-player.png` (A), `2-cores.png`, `5-slider.png` (Maré).

- **Palco** (em cima): capa, letra ou vídeo. Tocar na capa troca por letra e vice-versa; o resto não se move.
- **Água** (embaixo): título, artista, favorita e controles sobre o reflexo borrado da capa.
- Rodapé: Letra, Fila, Dormir e Saída (o seletor de áudio do Android).
- Arrastar para o lado no palco troca de faixa; para baixo fecha. **[minha decisão]**

### 3.2 Barra de progresso "Maré" **[escolhido]**

A superfície da água é o desenho do volume da música inteira. O que já tocou é preenchido com o acento; o que falta é só contorno. A gota corre numa linha fixa.

Medido em 7 músicas (`telas/6-mare.png`): em volume direto, a maioria vira um muro (em uma delas, só 3 dB entre os trechos baixos e altos). Por isso o desenho usa **contraste por música**:

1. volume médio (RMS) em 200 trechos, em dB;
2. piso = o maior entre o percentil 8 e (teto − 18 dB); teto = percentil 97; diferença mínima de 4 dB, para não inventar relevo em ruído constante;
3. normaliza, eleva a 1,3, soma um mínimo visível e suaviza.

O código usado na medição está em `mockups/medir.py`.

Regras:

- Calculada uma vez por faixa, em baixa prioridade, e guardada no banco. No PC, a decodificação levou cerca de 1 s por música; no celular, medir na etapa 1.
- Prioridade: a faixa atual, depois a próxima. Nunca a biblioteca inteira de uma vez, por causa da bateria.
- Faixa do servidor: só depois de baixada inteira. Até lá a linha é lisa e **funciona normalmente**; o desenho sobe quando fica pronto.
- Mais de 20 minutos (mix, podcast): linha lisa, sem cálculo. **[minha decisão]**
- A área de toque tem pelo menos 48 dp de altura. Ao arrastar, aparece o tempo do ponto.
- Leitor de tela: é uma barra ajustável, com posição e duração faladas.
- Com "remover animações" ligado no Android, o desenho aparece sem subir.
- No miniplayer, uma linha simples, com o trecho tocado no acento. (Os mockups da biblioteca ainda mostram a onda antiga ali.)

### 3.3 Cores conforme a capa

- Mesmo cálculo do desktop (`capa::cor_dominante`): histograma de matiz em 24 baldes, com peso saturação × valor.
- Do matiz saem fundo, água, chapas, texto e acento em OKLCH, com luminosidade fixa. Assim o contraste não depende da capa; texto principal com pelo menos 4,5:1.
- Vale para o app inteiro e muda com transição suave ao trocar de faixa.
- Sem capa ou capa em cinza: a paleta do Furinar (`#0b1a2b`, `#3da9d6`).
- A estrela de favorita é sempre dourada.
- Só tema escuro na primeira versão. **[minha decisão]**

### 3.4 Biblioteca (`3-biblioteca.png`)

- Três abas: **Início**, **Biblioteca**, **Buscar**. Configurações no topo.
- Início: atalhos (Favoritas, Mais tocadas, Baixadas, Vídeos), "Continue ouvindo" e "Chegou agora".
- Biblioteca: Músicas, Álbuns, Artistas, Playlists, Vídeos; filtro Tudo / No celular / nome do servidor; ordenação lembrada por guia.
- O ícone na linha diz de onde vem: celular, nuvem ou baixada.
- Tocar numa faixa toca a lista visível a partir dela. No menu: tocar a seguir, pôr na fila, adicionar a playlist, baixar, ir ao álbum, ir ao artista.
- Busca sem ligar para acento e maiúscula, como no desktop.
- A mesma música no celular e no servidor (título, artista e álbum iguais, sem acento, e duração com até 2 s de diferença) aparece uma vez, tocando a do celular. Duplicatas **dentro** da mesma fonte continuam aparecendo: não cabe ao app esconder arquivos. **[minha decisão]**

### 3.5 Vídeo com letra (`4-video.png`)

- Em pé: vídeo no palco, letra logo abaixo. Deitado: tela cheia, letra por cima, controles somem após 3 s.
- A letra pode ser desligada. Com a tela apagada ou o app em segundo plano, o áudio continua.
- **Só vídeos do celular.** O Navidrome não serve vídeo e declara que não vai servir.
- Só entram vídeos de pastas escolhidas pelo usuário; `Music` é sugerida. Nunca a câmera inteira. **[minha decisão]**

### 3.6 Letras

Ordem de procura: `.lrc` ao lado do arquivo, letra embutida, servidor (`getLyricsBySongId`), cache, LRCLIB.

- Preenchimento por linha; palavra por palavra quando o arquivo traz os tempos.
- Tocar numa linha pula para ela. Rolar com o dedo pausa o acompanhamento por 4 s.
- Texto sem tempos aparece inteiro, sem destaque.
- LRCLIB ligado por padrão, com opção de desligar, como no desktop. Só envia título, artista, álbum e duração.
- **Limite do Android:** a permissão de música não deixa ler `.lrc`, porque não é arquivo de áudio. Para usá-los, o usuário escolhe a pasta uma vez. O app só pede isso em "Usar arquivos .lrc" ou ao adicionar uma pasta.

## 4. Como o som funciona

- Um serviço de mídia (`MediaSessionService`) é dono da reprodução; a tela é só um controle. Fechar a tela não para a música.
- Notificação, tela de bloqueio, botões do fone, foco de áudio (ligação pausa, aviso abaixa o volume).
- **Fone desconectado pausa** e nunca passa sozinho para o alto-falante, como no desktop.
- Gapless sempre. ReplayGain e `R128_TRACK_GAIN` com a conta do desktop.
- Aleatório inteligente (todas uma vez antes de repetir) e "anterior" voltando ao que tocou de verdade.
- Ao reabrir: mesma fila, faixa e posição, em pausa.
- Temporizador: 15, 30, 60 min ou fim da faixa, com o volume descendo.
- Crossfade de 3, 6 ou 10 s na etapa 4: exige dois players ao mesmo tempo. Faixas seguidas do mesmo álbum não se misturam. O serviço já nasce com o player atrás de uma interface própria, para isso não virar reescrita.

## 5. Servidor (Subsonic/Navidrome)

- Um servidor na primeira versão, como no desktop. Endereço, usuário e senha; a senha nunca é guardada, só sal + token, cifrados com chave do Android Keystore e fora do backup.
- Credencial no corpo de POST, redirecionamento recusado, erros sem endereço. **A provar no começo da etapa 2:** o streaming por POST aceitar avanço e retomada no Navidrome. Se não aceitar, o áudio vai por GET com token, e isso fica escrito na tela do servidor.
- HTTP sem criptografia só depois de um aviso claro. Tailscale e rede local são casos legítimos.
- **Biblioteca sincronizada para o celular** (`search3` com busca vazia, em páginas): navegar e buscar é instantâneo e funciona offline. Atualiza ao abrir, no máximo de hora em hora, e ao puxar a lista.
- **Toca enquanto baixa**, sempre o arquivo original. O que foi ouvido fica guardado (2 GB por padrão, ajustável; sai o que está há mais tempo sem tocar). "Baixar" fixa a faixa, o álbum ou a playlist, fora desse limite.
- A próxima faixa é adiantada. Em dados móveis isso é uma opção, ligada por padrão.
- Favoritas e playlists do servidor vão e voltam. Mudança feita offline entra numa fila e segue depois; em conflito vale a mais recente. Playlist de outra pessoa ou inteligente é só leitura.
- Escutas são avisadas ao servidor (`scrobble`), com fila offline.
- Sem rede e sem cache: avisa e para. Faixa que sumiu do servidor: avisa e pula.
- Testado num Navidrome de teste e num servidor falso nos testes automáticos. Nada de escrita no servidor real sem ele pedir.

## 6. Por dentro

Dois módulos: `nucleo` (Kotlin puro, sem Android: letras, Maré, cores, ganho, busca) e `app`, com pacotes por área: `som`, `biblioteca`, `servidor`, `letras`, `telas`. Código e comentários em português, como no desktop.

| Assunto | Decisão **[minha decisão]** |
|---|---|
| Android mínimo | 8.0 (API 26) |
| Banco | SQLite do próprio Android: faixas, álbuns, playlists, favoritas, contagens, marés, filas de envio |
| Imagens | Coil |
| Rede | OkHttp e kotlinx.serialization |
| Media3 | a última versão estável no dia de começar, não `rc` |
| Injeção | manual, sem framework |
| Fonte | Familjen Grotesk (licença OFL) em títulos e letras; a do sistema no resto e em japonês, chinês e coreano |
| Reflexo e névoa | imagem pequena pré-borrada, calculada uma vez por capa |
| Idiomas | português e inglês |
| Identificador do app | `io.github.lokkol17.furinar` (**permanente** depois de publicado) |
| Licença | BSD-3-Clause, como o desktop |
| Repositório | separado, `furinar-mobile`, para os lançamentos não mexerem no "latest" do desktop |

Áudio do celular: o que o Android marca como música e tem 30 s ou mais, sem toques, notificações nem áudios de WhatsApp. Pastas podem ser excluídas.

**Metas de leveza**, medidas a cada etapa: APK até 15 MB, abertura fria até 1 s e lista com 5 mil faixas rolando sem engasgo no celular do usuário.

## 7. Etapas

Cada etapa termina com um APK para o usuário testar e **só avança depois do OK dele**.

1. **Toca o que está no celular.** Biblioteca local, player palco e água, Maré, cores, letras, fila, favoritas, playlists locais, notificação, gapless, ReplayGain, dormir, retomar.
2. **Navidrome.** Conta, sincronização, tocar enquanto baixa, offline, favoritas, playlists, escutas.
3. **Vídeo com letra.** Pastas de vídeo, palco com vídeo, tela cheia deitada. Formatos: MP4, MKV e WebM; AVI entra se o teste passar.
4. **Acabamento.** Crossfade, widget, Android Auto, Last.fm e ListenBrainz, importar playlists `.m3u8`.
5. **Publicação.** Prints e textos com a biblioteca fictícia da demo, página no site, versão no GitHub com conferência SHA-256, F-Droid, e depois Play Store se ele quiser.

A primeira versão pública sai depois da etapa 3 ou da 4, à escolha dele.

### Fora da primeira versão

Chromecast, tema claro, mais de um servidor, Jellyfin, editar tags, identificar pelo som (AcoustID), Discord, Wear OS, visualizador de espectro, fundos personalizados e sincronizar com o Furinar do desktop.

## 8. Riscos

- **Fabricantes que matam apps em segundo plano:** testar com a tela apagada por uma hora no celular do usuário já na etapa 1.
- **Publicação:** na Play Store, conta pessoal nova precisa de 12 testadores por 14 dias seguidos. No Brasil, a verificação de desenvolvedor vale hoje só para algumas lojas; em 2027 deve valer para qualquer instalação. A conta gratuita cobre só 50 aparelhos; a completa custa US$ 25 e pede identidade.
- **Marca:** o Furinar é projeto de fã inspirado na Furina, de Genshin Impact. Uma loja pode questionar nome, ícone ou texto; manter o aviso de não afiliação e não usar arte oficial.
- **Chave de assinatura:** perdê-la impede atualizar quem já instalou. Fica fora do repositório, com cópia de segurança indicada pelo usuário.

## 9. O que depende do autor

Antes da primeira versão pública: confirmar o identificador do app e guardar a chave de assinatura (veja [PUBLICAR.md](PUBLICAR.md)).

## 10. Livre para quem constrói

Medidas exatas, animações, estrutura interna dos pacotes, esquema do banco, textos de erro e estados vazios, desde que respeitem as telas aprovadas e as seções 1, 3, 4 e 5.

## 11. Mudanças depois da aprovação

Todas em decisões de quem constrói; nada do que o usuário pediu ou escolheu mudou.

- **Dois módulos em vez de um.** A máquina de build é lenta; a lógica pura em `nucleo` é testada em segundos, sem Android nem emulador.
- **SQLite direto em vez de Room.** O Room gera código a cada build.
- **Ganho só reduz (etapa 1).** O ajuste de volume é aplicado no player, que não passa de 100%. Faixas gravadas muito baixas não são aumentadas.
- **Aleatório é um só:** todas uma vez antes de repetir, começando pela faixa atual. O sorteio puro do desktop fica de fora.
- **`HttpURLConnection` e `org.json`** no lugar de OkHttp e de um gerador de código: menos dependências e build mais rápido.
- **"Tocar" num álbum ou playlist desliga o aleatório;** "Embaralhar" o liga.
- **Dormir no fim da música** para sem baixar o volume antes; por tempo, baixa nos últimos 30 s.
- **Equalizador e velocidade** entraram na 0.6: dez faixas de 31 Hz a 16 kHz, ±12 dB. O som baixa sozinho o necessário para não estourar.
- **Reordenar uma playlist do servidor** manda a lista inteira, porque a API não tem "mover". Ela é montada na hora sobre a que está lá, para não apagar o que outro aparelho pôs.
- **Certificados instalados pelo usuário** valem para o servidor de música, e só para ele; os outros serviços exigem HTTPS com certificado do sistema.
- **Favoritas e playlists que já existiam no celular** não são enviadas ao servidor ao conectar. Uma playlist nova só vai para lá com "Guardar no servidor".
- **Baixadas que somem do servidor** continuam no celular. Se o servidor foi refeito e a mesma música voltou com outro id, o download passa para ela.
- **Vídeos** ficam em pastas que o usuário escolhe, sem pedir acesso à galeria. O nome do arquivo dá o título e o artista; as etiquetas do MKV não são lidas.
- **Letra sobre o vídeo** começa ligada.
- **Last.fm com a chave do próprio usuário,** como no desktop: o app não carrega uma chave que alguém possa extrair.
- **Android Auto:** a biblioteca só é mostrada a quem o Android reconhece como confiável, ao carro e ao assistente do Google. As capas saem por endereços sorteados.
- **Widget** feito com `RemoteViews`, sem a biblioteca Glance.
- **O app não pede a permissão de notificações.** Os controles de mídia aparecem sem ela.
- **Gêneros e décadas** (0.7) são uma aba da biblioteca. Um gênero com nomes escritos de jeitos diferentes conta como um. A música do celular sem gênero ou ano usa os do servidor, quando está nos dois.
- **Continuar tocando** (0.7) vem ligado. Na última da fila entram dez músicas parecidas, por gênero, artista e época, com um pouco de sorte e sem as ouvidas há pouco. Tudo é calculado no celular. O que o usuário põe na fila fica antes das sugestões, e repetir as desliga. Em rede cobrada só entram músicas que já estão no celular, a não ser que a atual já venha da internet.
- **Cópia de segurança** (0.7) é um arquivo JSON que o usuário guarda onde quiser, com playlists, favoritas, contagens e ajustes. Contas, senhas e pastas não entram. Cada música leva título, artista, álbum e duração, para ser achada mesmo em outro lugar. Restaurar soma ao que existe: contagens ficam com o maior número, e playlists de mesmo nome recebem só o que falta. Repetir não duplica nada.
- **A fila abre inteira,** já na música atual. Pela metade, a atual podia ficar fora da tela.
- **A onda da Maré é a própria água** (0.7.1), a pedido do autor: o reflexo da capa começa na crista da onda e segue contínuo para baixo da linha. O que já tocou não é mais um preenchimento, e sim um brilho do acento que some com a profundidade. Com o celular deitado e no vídeo em tela cheia, onde não há água embaixo, a onda é translúcida e deixa ver o fundo.
- **Início voltado ao aleatório** (0.7.2), escolhido pelo autor entre mockups: quem usa o app não navega por álbuns, e sim embaralha tudo. O palco mostra a música em que parou, com os controles; por isso o player pequeno some enquanto ele está à vista. "Embaralhar tudo" usa sempre a biblioteca inteira, também em rede cobrada. Sem rede nenhuma, entram só as músicas que estão no celular, porque as outras não tocariam.
- **O aleatório não é sorteio puro** (0.7.2). As músicas de um artista se repartem por igual na fila, a partir de um ponto sorteado, e as ouvidas nos últimos sete dias tendem ao fim. Todas continuam tocando uma vez antes de repetir.
- **Desfazer** (0.7.2) aparece ao embaralhar pelo Início ou pela Biblioteca, porque é fácil perder uma fila montada com um toque.
- **Música sem capa** (0.7.2) ganha o desenho de uma gota na água, com a cor tirada do título e do artista. Ele passa pelo mesmo caminho de uma capa, então o player, o widget e a tela de bloqueio seguem a cor dele.
- **Aviso de versão nova** (0.7.2): uma pergunta por dia à API pública do GitHub, sem nada do usuário ou do aparelho. O app só abre a página da versão, montada com um número conferido; não baixa nem instala. Vem ligado e pode ser desligado.
- **Busca** (0.7.4). O conserto de erros só entra quando o que foi digitado não acha nada, usa as palavras da própria biblioteca e não mexe em palavras de menos de quatro letras. As últimas cinco buscas ficam só no celular, fora da cópia de segurança, e dá para apagá-las.
- **Páginas de grupo com palco** (0.7.4), escolhidas pelo autor entre mockups. Até quatro capas de álbuns diferentes dividem o palco, e a cor dominante delas vale para o app enquanto a página está à vista; o player usa sempre a cor da música. A onda ali fica parada, para não parecer a barra de progresso. Com o celular deitado não há palco.
- **Música sem letra** (0.7.4): a capa fica, com um aviso que some em quatro segundos. Quando há o que fazer (tentar de novo ou ligar a busca na internet), o aviso fica e serve de botão.
- **Ordem da Biblioteca** (0.7.4): Músicas, Playlists, Artistas, Gêneros, Álbuns e Vídeos, pelo que mais se usa.
- **Opinião de quem usa** (0.7.5): o app só abre uma mensagem começada, no GitHub ou no e-mail. Um formulário próprio pediria um servidor e enviaria dados sem a pessoa ver. O convite no Início aparece uma vez só, depois de três dias e vinte músicas, e nunca junto com o aviso de versão nova.
- **A Maré é medida antes de a música entrar** (0.7.6): a atual e as duas próximas da fila, uma vez cada. Quem pula não perde o que já foi medido. Medir só amostras de cada trecho seria mais rápido, mas em MP3 o decodificador do Android reconta o tempo e o desenho sai errado; por isso a música é lida inteira.
- **O resto da biblioteca é medido durante a carga** (0.7.7), só com a tela apagada e em partes de até quatro minutos, por um trabalho agendado do Android. Uma que não dá para medir não é tentada de novo ali, só quando tocar. Cada onda guardada tem 200 bytes. As do servidor entram depois de baixadas.
- **App de música padrão** (0.7.8): o Android puro não tem essa escolha; cada fabricante usa um sinal diferente, e o Furinar declara todos os conhecidos. Um arquivo de fora da biblioteca toca com a chave `fora:`, sem favorita, playlist nem contagem, e sai da fila quando o app é reaberto.
- **Embaralhar de fora do app** (0.7.9): o botão das configurações rápidas monta a fila e manda o serviço de música tocar, sem abrir nada. Sem músicas à vista, ou se o Android não deixar, o app abre. O atalho do ícone abre o app, para dar para desfazer.
- **Mais disso, menos disso** (0.7.9) são só dois gostos, guardados por música e só neste celular. A preferida cai no primeiro terço da fila, em vez de repetir. A que saiu do aleatório também não entra em "Continuar tocando" nem em "Para redescobrir", mas toca quando é escolhida; com o aleatório desligado, volta ao lugar dela. Uma lista só de músicas excluídas toca assim mesmo.
- **Retrospectiva** (0.7.9): cada escuta guarda a hora, o título e o artista, para o resumo não perder as músicas já apagadas. As contagens de antes não têm data e ficam de fora. Tudo é calculado no celular, e a imagem só sai dele se a pessoa a compartilhar. O aviso no Início vale nos sete primeiros dias do mês, a partir de vinte músicas ouvidas; em janeiro é o do ano, a partir de cem.
- **Água no ritmo** (0.7.9): o grave é medido no mesmo ponto em que o equalizador age, só com o player aberto, e guardado até a hora em que o som sai. Quem balança é o reflexo; a onda fica firme, porque é a barra de progresso. Não há movimento na economia de bateria nem com as animações do Android desligadas.
