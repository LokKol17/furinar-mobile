# Publicar uma versão

## A chave, uma vez só

O Android só aceita uma atualização assinada com a mesma chave da versão instalada. **Quem perde a chave não consegue mais atualizar o app de ninguém.** Guarde o arquivo e a senha em dois lugares, fora deste repositório.

```sh
keytool -genkeypair -v -keystore furinar.jks -alias furinar -keyalg RSA -keysize 4096 -validity 10000
```

O `keytool` vem com o JDK e pergunta a senha. O nome que ele pede fica visível em todo APK assinado: use só `Furinar`.

Depois, cadastre os segredos no GitHub. Os comandos leem o valor sem mostrá-lo:

```sh
base64 -w0 furinar.jks | gh secret set FURINAR_CHAVE_BASE64
gh secret set FURINAR_CHAVE_SENHA
```

## Cada versão

1. Suba `versionCode` (sempre maior que o anterior) e `versionName` em `app/build.gradle.kts`.
2. Escreva a seção da versão no `CHANGELOG.md`: ela vira o texto da release.
3. Envie o `master` e espere o CI passar.
4. Crie e envie a tag: `git tag v1.0.0 && git push origin v1.0.0`.

O `release.yml` roda os testes, assina o APK e publica `furinar-android.apk` com o `SHA256SUMS`. Versões 0.x saem marcadas como prévia.

Para testar o build sem publicar, rode o mesmo workflow à mão: Actions, Release, Run workflow. O APK fica anexado à execução por 14 dias. Enquanto os segredos da chave não existem, sai uma prévia assinada com uma chave de testes diferente a cada vez, que não instala por cima de outra.

## Na própria máquina

```sh
read -rs FURINAR_CHAVE_SENHA && export FURINAR_CHAVE_SENHA
FURINAR_CHAVE=/caminho/furinar.jks ./gradlew :app:assembleRelease
```

Sem `FURINAR_CHAVE`, sai uma prévia: outro identificador (`.previa`) e chave de testes. Ela não recebe atualização da versão publicada, e os dados passam pela cópia de segurança, nas Configurações.
