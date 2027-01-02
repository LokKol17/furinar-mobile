# Changelog

O formato é baseado no [Keep a Changelog](https://keepachangelog.com/pt-BR/), e o projeto segue o [Semantic Versioning](https://semver.org/lang/pt-BR/). As versões antes da 1.0 são prévias.

## [Unreleased]

## [0.7.9] - 2027-01-02

### Adicionado

- Embaralhar tudo sem abrir o app: segurando o ícone do Furinar ou pelo botão Embaralhar das configurações rápidas do Android.
- No menu de uma música, "Tocar mais vezes no aleatório" e "Tirar do aleatório". As que ficaram de fora aparecem em Configurações.
- Retrospectiva: o que você mais ouviu em cada mês e ano, num cartão para compartilhar. Fica em Mais tocadas, e o Início avisa quando a do mês fica pronta. O histórico começa nesta versão, fica só no celular e pode ser apagado.
- No player, o reflexo da capa balança com o grave da música. Dá para desligar, e a economia de bateria o deixa parado.
- A cópia de segurança leva também o histórico e as escolhas do aleatório.

## [0.7.8] - 2027-01-01

### Adicionado

- O Furinar se apresenta ao Android como app de música: aparece para abrir arquivos de áudio de outros apps e pode ser escolhido como padrão onde o celular oferece essa opção.
- Um arquivo aberto de fora toca mesmo que não esteja na biblioteca.
- "Toque tal música", dito ao assistente do celular, procura na biblioteca.

## [0.7.7] - 2027-01-01

### Alterado

- Com o celular carregando e a tela apagada, o Furinar mede aos poucos a onda das músicas que ainda não têm uma. Assim ela já aparece na primeira vez que a música toca. Ele para se o celular esquentar e cede a vez à música que estiver tocando.

## [0.7.6] - 2027-01-01

### Corrigido

- A onda da barra de progresso às vezes não aparecia, e ficava uma linha reta. Medir o volume da música demorava, e pular antes do fim perdia o que já tinha sido medido. Agora a medição é mais rápida, continua de onde parou, e as próximas da fila são medidas antes de tocar.

## [0.7.5] - 2027-01-01

### Adicionado

- "Contar um problema ou ideia", nas Configurações: abre uma mensagem começada no GitHub ou no e-mail, com a versão do app, a do Android e o modelo do celular. Você vê tudo antes de enviar.
- Depois de alguns dias de uso, o Início pergunta, uma única vez, o que você acha do app.

### Corrigido

- Em inglês, a tela de boas-vindas dizia que nada saía do aparelho, mas a busca de letras na internet envia o nome da música. Agora ela fala só dos arquivos, que de fato não saem.

## [0.7.4] - 2027-01-01

### Adicionado

- Buscar mostra, antes de você digitar, as últimas buscas e cartões de gêneros e décadas.
- A busca acha mesmo com erro de digitação e diz qual nome usou.
- As páginas de playlist, artista, gênero e década ganharam um palco com as capas delas refletidas na água, e o app pega a cor da página.

### Alterado

- Na busca, a música que mais combina vem em destaque, e as músicas vêm antes de artistas e álbuns.
- Nas páginas de grupo, o botão principal é Embaralhar, com "Desfazer". Num álbum, continua sendo Tocar.
- A página do artista começa pelas mais ouvidas, e os álbuns ficam no fim.
- Com a letra ligada, uma música sem letra mostra a capa e um aviso curto, em vez de uma tela vazia. A letra volta na próxima que tiver.
- Na Biblioteca, Playlists vem logo depois de Músicas, e Álbuns foi para perto do fim. Criar e importar playlist ficam no botão Nova.

## [0.7.3] - 2027-01-01

### Corrigido

- Arrastar a capa de lado várias vezes seguidas podia deixá-la parada fora do lugar, no Início e no player. O gesto de fechar o player para baixo tinha o mesmo defeito.
- O nome do cartão "Chegaram agora" não cabia; virou "Novas".

## [0.7.2] - 2027-01-01

### Adicionado

- Início novo, feito para quem põe tudo no aleatório: a música em que você parou, com a onda no ponto certo, e um botão grande que embaralha a biblioteca inteira. Enquanto toca, a onda anda e arrastar de lado troca de música.
- "Embaralhar só…": favoritas, um gênero, uma década, as mais tocadas ou as esquecidas. Toque para embaralhar, segure para abrir a lista.
- "Desfazer" depois de embaralhar: a fila de antes volta, no mesmo ponto.
- Músicas sem capa ganham um desenho próprio, uma gota caindo na água, cada uma numa cor.
- Aviso de versão nova. O app pergunta ao GitHub uma vez por dia, e dá para desligar em Configurações.

### Alterado

- O aleatório espalha os artistas pela fila e deixa para depois o que você ouviu nos últimos dias.
- "Chegaram agora" e "Para redescobrir" mostram músicas, e não álbuns.

## [0.7.1] - 2026-12-31

### Alterado

- As ondas da Maré agora são água, e não uma cor chapada: o reflexo da capa começa na crista e continua para baixo. O que já tocou ganha um brilho da cor da capa, que some no fundo.

## [0.7.0] - 2026-12-31

### Adicionado

- Gêneros e décadas na Biblioteca, que se cruzam, e "Ir ao gênero" no menu da música.
- Continuar tocando: no fim da fila seguem músicas parecidas da própria biblioteca.
- Cópia de segurança num arquivo, com playlists, favoritas, contagens e ajustes. Contas e senhas não entram.

### Alterado

- A fila abre inteira, já na música que está tocando.

### Corrigido

- Quando o servidor era refeito, as músicas baixadas apareciam duas vezes.

## [0.6.0] - 2026-12-31

### Adicionado

- Equalizador de dez faixas e velocidade de 0,5× a 2×.
- Mudar a ordem da fila e das playlists arrastando.
- Alça para rolar listas compridas, e "Para redescobrir" no início.

### Alterado

- Player redesenhado para o celular deitado.

### Corrigido

- Uma playlist do servidor com a mesma música duas vezes fechava o app.

## Antes da 0.6.0

Músicas do celular e de servidores Subsonic numa biblioteca só, downloads, Maré, letras sincronizadas, videoclipes com letra, transição entre músicas, ReplayGain, widget, Android Auto, Last.fm e ListenBrainz.
