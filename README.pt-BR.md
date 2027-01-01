<div align="center">

<img src="docs/imagens/icone.png" width="112" alt="" />

# Furinar para Android

**Suas músicas, seu servidor e seus vídeos, nas cores da capa.**

[English](README.md) | Português

<img src="docs/imagens/player.webp" width="24%" alt="O player: a capa se desfaz no próprio reflexo, e a barra de progresso é a linha d'água, com o desenho do volume da música" />
<img src="docs/imagens/letra.webp" width="24%" alt="Letra sincronizada enchendo conforme é cantada" />
<img src="docs/imagens/playlist.webp" width="24%" alt="Uma playlist, com as capas dela refletidas na água e o botão de embaralhar" />
<img src="docs/imagens/inicio.webp" width="24%" alt="Início, com a última música, o botão de embaralhar e as músicas recentes" />

<img src="docs/imagens/video.webp" width="97%" alt="Um videoclipe em tela cheia com a letra por cima" />

</div>

O Furinar é um player de música gratuito. Ele toca as músicas do celular e as do seu Navidrome ou servidor Subsonic, numa biblioteca só. Sem anúncios, sem conta e sem rastreamento. É o irmão Android do [Furinar para Windows e Linux](https://github.com/LokKol17/furinar).

## O que ele faz

- **Segue a capa.** O fundo, os botões e o widget usam as cores do álbum que está tocando.
- **Embaralha com um toque.** A biblioteca inteira, ou só as favoritas, um gênero ou uma década. O aleatório espalha os artistas e deixa para depois o que você ouviu há pouco.
- **Maré, a barra de progresso.** As ondas sobem e descem com o volume da música: dá para ver o verso calmo e o refrão antes de chegar neles.
- **Busca que perdoa.** "Bethoven" acha Beethoven, e a melhor música já vem com o botão de tocar.
- **Letra sincronizada.** Do próprio arquivo, de arquivos `.lrc`, do servidor ou do [LRCLIB](https://lrclib.net). Toque numa linha para ir até ela.
- **Uma biblioteca só.** A música que está no celular e no servidor aparece uma vez, e toca do celular.
- **Funciona sem internet.** Baixe músicas, álbuns e playlists. O que você já ouviu também fica, até o limite que você escolher.
- **Videoclipes.** MP4, MKV, WebM e AVI das pastas que você escolher, em tela cheia e com a letra por cima.
- **Gêneros e décadas.** Navegue por um ou pelo outro, ou cruze os dois: o jazz dos anos 90, por exemplo.
- **Continua tocando.** Quando a fila acaba, seguem músicas parecidas da sua própria biblioteca. A escolha é feita no celular, e um toque desliga.
- **O som do seu jeito.** Equalizador de dez faixas com ajustes prontos e velocidade de 0,5× a 2×.
- **Seus dados são seus.** Guarde playlists, favoritas, contagens e ajustes num arquivo e restaure em outro celular.
- **E o resto.** Reprodução sem pausas, transição entre músicas, ReplayGain, temporizador, widget, Android Auto, botões do fone, importação de `.m3u8`, Last.fm e ListenBrainz.

## Privacidade

O Furinar só conversa com o servidor que você configurar, com o LRCLIB para buscar letras, com o GitHub, uma vez por dia, para saber se saiu uma versão nova, e com o Last.fm ou o ListenBrainz, se você os conectar. As letras da internet e o aviso de versão podem ser desligados. A senha do servidor não fica guardada: o celular guarda um código cifrado, fora do backup. O app pede acesso aos arquivos de áudio e a mais nada; nos vídeos, só vê as pastas que você escolher.

## Requisitos

Android 8.0 ou mais novo. Em português e inglês.

## Compilar

É preciso ter o JDK 21 e o SDK do Android.

```sh
./gradlew :nucleo:test            # letras, cores, protocolo do servidor: só JVM, em segundos
./gradlew :app:assembleDebug      # o app
```

O `nucleo` tem a lógica que não precisa do Android, e o `app` tem o resto: Kotlin, Jetpack Compose e Media3. Sem uma chave de assinatura, `:app:assembleRelease` gera uma prévia, que convive com o app publicado. O desenho do projeto está em [`docs/DESENHO.md`](docs/DESENHO.md).

## Créditos

[Licença BSD de 3 cláusulas](LICENSE): use, mude e compartilhe à vontade, desde que mantenha o crédito ao projeto original. Fonte: [Familjen Grotesk](https://github.com/Familjen/Familjen-Grotesk), SIL Open Font License. As músicas, os artistas e as capas das imagens são inventados.

Inspirado na **Furina**, de *Genshin Impact*. É um projeto de fã, sem ligação com a HoYoverse.
