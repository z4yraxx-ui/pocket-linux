# Plano: app de programação para Android (rascunho)

Ideia: um app para programar em C++ direto no celular (estilo VS Code), com acesso às pastas do Android,
compilação de verdade e, depois, programas gráficos renderizados com a GPU. Este arquivo é um rascunho
para revisar; nada aqui está decidido.

## O que já existe e será reaproveitado

- Debian ARM64 rodando por PRoot, instalador do rootfs com verificação de integridade.
- Terminal de verdade (PTY), serviço em segundo plano, tratamento de bateria.
- Servidor X (Termux:X11, GPL-3.0) para programas gráficos do Debian, renderização por software.
- Código nativo com CMake e NDK (`pty.c`).
- Pasta `~/Android` ligando os arquivos compartilhados do celular ao Debian.

## Etapas

1. **Protótipo (esta branch):** cartão "Programar" que instala `g++` e `cmake`, cria um projeto C++
   em `~/projetos/ola`, compila com o CMake e roda. Valida o fluxo de compilar dentro do Debian.
2. **Projetos:** pasta de projetos escolhida pelo usuário (incluindo pastas do Android), lista de
   projetos, botão compilar/rodar por projeto, erros do compilador clicáveis.
3. **Editor:** avaliar o Acode (licença MIT, interface web em WebView) como editor, ou um editor
   próprio mais simples. Conferir a licença das dependências antes de copiar código.
4. **Ferramentas de linguagem:** LSP (clangd) rodando no Debian para autocompletar e erros.
5. **Gráficos:** programa SDL2 + OpenGL no servidor X atual (software: llvmpipe ou lavapipe) para
   medir o desempenho real.
6. **GPU:** investigar o caminho nativo com NDK (OpenGL ES ou Vulkan numa `SurfaceView`) e o driver
   Turnip (Adreno) como alternativa. Depende do modelo do processador.
7. **Áudio:** investigar uma ponte de som entre o Debian e o Android (PulseAudio ou PipeWire).
   É o ponto mais incerto; não prometido.

## Decisões em aberto

- Mesmo repositório (segundo app/módulo) ou repositório separado depois que estabilizar.
- Escopo do editor: só C++ no início, sem extensões.
- Onde ficam os projetos: dentro do Debian ou nas pastas do Android.
- Modelo de GPU do celular (define se o Turnip é opção).

## Riscos conhecidos

- A GPU do celular não é acessível pelo Debian dentro do PRoot; o caminho com GPU precisa de uma ponte
  ou de código nativo no lado do Android.
- PRoot é mais lento que o Linux nativo com muitos arquivos pequenos (clones, instalações).
- Com `--link2symlink` o PRoot não aceita hardlinks de verdade; ferramentas que dependem deles
  (como o `uv`) falham, e o `pip` funciona.
