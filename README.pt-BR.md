<div align="center">

<img src="docs/imagens/icone.png" width="120" alt="" />

# Furinar para Android

**Suas músicas, seu servidor e seus vídeos, nas cores da capa.**

[![Versão](https://img.shields.io/github/v/release/LokKol17/furinar-mobile?include_prereleases&style=flat-square&color=3da9d6&label=release)](https://github.com/LokKol17/furinar-mobile/releases)
![Android 8.0 ou mais novo](https://img.shields.io/badge/Android-8.0%20ou%20mais%20novo-3da9d6?style=flat-square)
![3 MB](https://img.shields.io/badge/APK-3%20MB-0b1a2b?style=flat-square)
![Kotlin e Compose](https://img.shields.io/badge/Kotlin%20%2B%20Compose-c9a050?style=flat-square)
[![Licença](https://img.shields.io/badge/licen%C3%A7a-BSD--3--Clause-lightgrey?style=flat-square)](LICENSE)

**[⬇ Baixar o APK](https://github.com/LokKol17/furinar-mobile/releases)** &nbsp;·&nbsp; [Como instalar](#instalar) &nbsp;·&nbsp; [Para Windows e Linux](https://github.com/LokKol17/furinar/blob/master/README.pt-BR.md)

[English](README.md) | Português

<br>

<img src="docs/imagens/pt/inicio.webp" width="31%" alt="Início, com a música que está tocando, um botão que embaralha a biblioteca inteira e cartões de gêneros e décadas" />
&nbsp;
<img src="docs/imagens/pt/demo.webp" width="31%" alt="Uma música aberta a partir da playlist, as capas passando de lado com as cores acompanhando, e a letra enchendo palavra por palavra" />
&nbsp;
<img src="docs/imagens/pt/player.webp" width="31%" alt="O player: a capa se desfaz no próprio reflexo, e a barra de progresso é uma onda com o desenho do volume da música" />

</div>

## Gratuito, e só sobre música

O Furinar toca as músicas do celular e as do seu Navidrome ou servidor Subsonic, numa biblioteca só. Sem anúncios, sem conta e sem rastreamento, num app de uns 3 MB.

O app inteiro pega as cores da capa. E a barra de progresso, a **Maré**, é a própria música: as ondas sobem e descem com o volume, e dá para ver o verso calmo e o refrão antes de chegar neles.

É o irmão Android do [Furinar para Windows e Linux](https://github.com/LokKol17/furinar/blob/master/README.pt-BR.md). Ainda é uma prévia, a caminho da 1.0.

## Destaques

<table>
<tr>
<td width="27%"><img src="docs/imagens/pt/playlist.webp" alt="Uma playlist, com as capas dela refletidas na água e um botão grande de embaralhar" /></td>
<td>

### É abrir e embaralhar

Um toque embaralha a biblioteca inteira, ou só as favoritas, um gênero ou uma década.

- O aleatório espalha os artistas e deixa para depois o que você ouviu há pouco
- Embaralhou sem querer? **Desfazer** traz a fila de volta, no mesmo ponto
- Tire uma música do aleatório, ou faça outra aparecer mais
- Um botão nas configurações rápidas embaralha tudo sem abrir o app
- Quando a fila acaba, seguem músicas parecidas da sua própria biblioteca
- A busca perdoa erros: "Bethoven" acha Beethoven
- **Sua retrospectiva** de cada mês e ano vira um cartão para compartilhar, feito no próprio celular

</td>
</tr>
</table>

<table>
<tr>
<td>

### Letra que canta junto

Ela enche **linha por linha, ou palavra por palavra** quando o arquivo tem os tempos. Toque numa linha para ir até ela.

- Do próprio arquivo, de uma pasta de arquivos `.lrc`, do servidor ou do [LRCLIB](https://lrclib.net)
- Também por cima dos videoclipes
- Música sem letra mostra a capa, e não uma tela vazia

</td>
<td width="27%"><img src="docs/imagens/pt/letra.webp" alt="Letra sincronizada, com a linha atual enchendo conforme é cantada" /></td>
</tr>
</table>

<table>
<tr>
<td width="50%"><img src="docs/imagens/servidor.webp" alt="Uma lista de músicas em que os ícones mostram o que está no servidor, o que foi baixado e o que está no celular" /></td>
<td>

### Celular e servidor, uma biblioteca só

Conecte ao **Navidrome** ou a qualquer servidor com a API do Subsonic. A música que está nos dois lugares aparece uma vez, e toca do celular.

- Baixe músicas, álbuns e playlists para **ouvir sem internet**
- O que você já ouviu também fica, até o limite que você escolher
- A senha nunca fica guardada, só um código cifrado

</td>
</tr>
</table>

### Videoclipes, com a letra por cima

MP4, MKV, WebM e AVI das pastas que você escolher, em tela cheia.

<img src="docs/imagens/video.webp" width="100%" alt="Um videoclipe em tela cheia com a letra por cima" />

### Para quem gosta de abrir o capô

- **Seus arquivos, intactos.** O servidor manda o original, nunca uma cópia convertida
- **Volume nivelado direito.** ReplayGain, e também as etiquetas `R128` próprias do Opus, na mesma referência
- **As ondas são medidas, não desenhadas.** O celular decodifica cada música para calcular o volume, uma vez só
- **Cuidado com o seu acesso.** O código nunca vai no endereço, onde poderia parar em registros, e redirecionamentos são recusados
- **Sem rastreador para achar.** Nenhuma biblioteca de anúncio, estatística ou relatório de falhas no APK. O código está todo aqui

<details>
<summary><b>Todos os recursos</b></summary>

### Reprodução
- Sem pausas entre as músicas, com transição opcional
- Volume nivelado (ReplayGain)
- Equalizador de dez faixas com ajustes prontos, e velocidade de 0,5× a 2×
- Temporizador para dormir
- Widget, tela de bloqueio, botões do fone e Android Auto

### Biblioteca
- Músicas, playlists, artistas, gêneros, álbuns e vídeos
- Gêneros e décadas podem ser cruzados: o jazz dos anos 90, por exemplo
- Playlists que dá para reordenar, e importação de `.m3u8` e `.m3u`
- As pastas que você não quer podem ficar de fora

### Servidor
- Navidrome e outros com a API do Subsonic
- A próxima música chega antes, então não há pausa
- Contagem de execuções enviada ao servidor, se você quiser

### Seus dados
- Playlists, favoritas, contagens e ajustes guardados num arquivo, para restaurar em outro celular
- Last.fm e ListenBrainz
- Em português e inglês

</details>

## Instalar

É preciso ter Android 8.0 ou mais novo.

1. No celular, abra a [página de versões](https://github.com/LokKol17/furinar-mobile/releases) e baixe o `furinar-android.apk` da mais nova.
2. Abra o arquivo. O Android pede para liberar a instalação pelo navegador; é normal para apps de fora da Play Store.
3. Abra o Furinar e permita o acesso às músicas. Para usar um servidor, vá em **Configurações › Servidor de música**.

**Para atualizar**, instale a versão nova por cima da antiga: nada se perde. O Furinar avisa quando sai uma.

Algo errado, ou uma ideia? No app, toque em **Configurações › Contar um problema ou ideia**, ou abra uma [issue](https://github.com/LokKol17/furinar-mobile/issues).

## O que vai para a internet

O Furinar não tem servidor próprio, e só conversa com estes:

| Serviço | Para quê | O que é enviado | Quando |
|---|---|---|---|
| LRCLIB | Letras | título, artista, álbum e duração | Quando a música não tem letra própria. Vem ligado, e dá para desligar |
| GitHub | Aviso de versão nova | nada sobre você nem sobre suas músicas | Uma vez por dia. Vem ligado, e dá para desligar |
| Seu servidor de música | Músicas, playlists e capas | usuário e código de acesso, e o que você abre ou toca | Se você conectar um |
| Last.fm e ListenBrainz | Histórico do que você ouve | as músicas que você toca | Se você os conectar |

O app pede acesso aos arquivos de áudio e a mais nada. Nos vídeos e nos arquivos `.lrc`, só vê as pastas que você escolher. O código de acesso ao servidor fica cifrado no celular e fora do backup. Num servidor sem HTTPS, ele passa pela rede sem proteção.

## Para quem programa

<details>
<summary>Compilar e testar</summary>

É preciso ter o JDK 21 e o SDK do Android.

```sh
./gradlew :nucleo:test            # letras, cores, protocolo do servidor: só JVM, em segundos
./gradlew :app:assembleDebug      # o app
```

O `nucleo` tem a lógica que não precisa do Android, e o `app` tem o resto: Kotlin, Jetpack Compose e Media3.

Sem uma chave de assinatura, `:app:assembleRelease` gera uma prévia, que convive com o app publicado. O desenho do projeto está em [`docs/DESENHO.md`](docs/DESENHO.md), e a publicação, em [`docs/PUBLICAR.md`](docs/PUBLICAR.md).

</details>

## Licença e créditos

[BSD de 3 cláusulas](LICENSE): use, mude e compartilhe à vontade, desde que mantenha o crédito ao projeto original. Fonte: [Familjen Grotesk](https://github.com/Familjen/Familjen-Grotesk), SIL Open Font License. As músicas, os artistas e as capas das imagens são inventados.

Inspirado na **Furina**, de *Genshin Impact*. É um projeto de fã, sem ligação com a HoYoverse.
