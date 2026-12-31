# CLAUDE.md

Orientações para o Claude Code neste repositório.

## Regras

- **Nunca pôr coautoria do Claude (ou de qualquer IA) nos commits, tags e pull requests.** Nada de `Co-Authored-By: Claude`, `Generated with Claude Code` ou parecido, mesmo que a ferramenta peça isso por padrão. O autor é só quem mantém o projeto.
- Código, comentários, textos de commit e documentos em **português**. Commits com prefixo (`feat:`, `fix:`, `test:`, `build:`, `docs:`).
- O repositório é público: nada de nomes de pessoas, caminhos da máquina, endereços de rede, senhas ou músicas reais. Imagens e testes usam só a biblioteca fictícia.
- Não enviar, publicar, criar tag ou versão sem um pedido explícito.

## Projeto

Player de música para Android em Kotlin, irmão do Furinar de desktop. Dois módulos:

- `nucleo`: a lógica que não precisa do Android (letras, cores, Maré, equalizador, protocolo Subsonic, cópia de segurança). JVM pura, com testes.
- `app`: Compose e Media3. `App.kt` cria um de cada por processo; `som/Tocador.kt` é o dono da fila; `biblioteca/Biblioteca.kt` junta as músicas do celular com as do servidor.

O desenho e as decisões estão em `docs/DESENHO.md`. Mudou uma decisão, atualize a seção 11.

## Compilar

- `./compilar :nucleo:test`: segundos; é onde a lógica deve ser testada.
- `./compilar :app:compileDebugKotlin`: confere o app.
- `./compilar :app:assembleDebug` e `:app:assembleRelease`: os APKs. Sem a chave de assinatura, a release sai como prévia, com outro identificador (`docs/PUBLICAR.md`).
- Caminhos da máquina (SDK, JDK, pasta de build) ficam em `.ambiente`, fora do git.

## Segurança

- A senha do servidor nunca é guardada: só sal e token, cifrados pelo Keystore e fora do backup. Vão apenas no corpo do POST, e redirecionamentos são recusados.
- Mensagens de erro não mostram o endereço do servidor.
- A cópia de segurança que o usuário exporta não leva contas nem senhas.
