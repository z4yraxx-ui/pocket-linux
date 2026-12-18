package com.pocketlinux.app

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface DevState {
    data object Idle : DevState

    /** Rodando: [line] é a última linha de saída (mostra que está andando). */
    data class Running(val line: String) : DevState

    /** Terminou bem; [output] é o que o programa imprimiu. */
    data class Done(val output: String) : DevState

    data class Failed(val message: String) : DevState

    /** Verdadeiro enquanto precisa manter o app vivo em segundo plano. */
    fun isBusy(): Boolean = this is Running
}

/**
 * Exemplos de programação dentro do Debian:
 * - texto: compila um "olá, mundo" em C++ com CMake e roda;
 * - gráfico: compila um triângulo com SDL2 + OpenGL e roda na janela do servidor X (sem LXQt),
 *   mostrando os quadros por segundo.
 */
object DevSession {
    private const val MAX_LOG_LINES = 400
    private const val RUN_MARKER = "[4/4]"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    private val _state = MutableStateFlow<DevState>(DevState.Idle)
    val state: StateFlow<DevState> = _state.asStateFlow()

    private val logLines = ArrayDeque<String>()

    private val ansi = Regex("\u001B\\[[0-9;?]*[ -/]*[@-~]")

    private fun log(line: String) {
        synchronized(logLines) {
            logLines.addLast(line)
            if (logLines.size > MAX_LOG_LINES) logLines.removeFirst()
        }
    }

    fun fullLog(): String = synchronized(logLines) { logLines.joinToString("\n") }

    private fun logTail(count: Int): String = synchronized(logLines) {
        logLines.takeLast(count).joinToString("\n")
    }

    private val mainCpp = """
        #include <iostream>
        #include <thread>

        int main() {
            std::cout << "Olá, mundo do PocketLinux!" << std::endl;
            std::cout << "Padrão C++: " << __cplusplus << std::endl;
            std::cout << "Núcleos do processador: " << std::thread::hardware_concurrency() << std::endl;
            return 0;
        }
    """.trimIndent()

    private val cmakeLists = """
        cmake_minimum_required(VERSION 3.16)
        project(ola CXX)
        set(CMAKE_CXX_STANDARD 20)
        set(CMAKE_CXX_STANDARD_REQUIRED ON)
        add_executable(ola main.cpp)
    """.trimIndent()

    private val triangleCpp = """
        #include <SDL2/SDL.h>
        #include <SDL2/SDL_opengl.h>
        #include <cstdio>

        int main() {
            if (SDL_Init(SDL_INIT_VIDEO) != 0) {
                std::printf("Erro no SDL: %s\n", SDL_GetError());
                return 1;
            }
            SDL_GL_SetAttribute(SDL_GL_CONTEXT_MAJOR_VERSION, 2);
            SDL_GL_SetAttribute(SDL_GL_CONTEXT_MINOR_VERSION, 1);
            SDL_Window* win = SDL_CreateWindow("PocketLinux: triângulo",
                SDL_WINDOWPOS_CENTERED, SDL_WINDOWPOS_CENTERED, 800, 600, SDL_WINDOW_OPENGL);
            if (!win) {
                std::printf("Erro na janela: %s\n", SDL_GetError());
                return 1;
            }
            SDL_GLContext ctx = SDL_GL_CreateContext(win);
            if (!ctx) {
                std::printf("Erro no OpenGL: %s\n", SDL_GetError());
                return 1;
            }
            std::printf("OpenGL: %s\n", glGetString(GL_VERSION));
            std::printf("Renderizador: %s\n", glGetString(GL_RENDERER));

            Uint32 inicio = SDL_GetTicks();
            int quadros = 0;
            bool rodando = true;
            while (rodando) {
                SDL_Event e;
                while (SDL_PollEvent(&e)) {
                    if (e.type == SDL_QUIT) rodando = false;
                }
                glClearColor(0.05f, 0.07f, 0.10f, 1.0f);
                glClear(GL_COLOR_BUFFER_BIT);
                glBegin(GL_TRIANGLES);
                glColor3f(0.5f, 1.0f, 0.7f); glVertex2f(0.0f, 0.6f);
                glColor3f(1.0f, 0.4f, 0.6f); glVertex2f(-0.6f, -0.5f);
                glColor3f(0.4f, 0.6f, 1.0f); glVertex2f(0.6f, -0.5f);
                glEnd();
                SDL_GL_SwapWindow(win);
                quadros++;
                Uint32 passado = SDL_GetTicks() - inicio;
                if (passado >= 5000) {
                    std::printf("Quadros por segundo: %.1f\n", quadros * 1000.0 / passado);
                    rodando = false;
                }
            }
            SDL_GL_DeleteContext(ctx);
            SDL_DestroyWindow(win);
            SDL_Quit();
            return 0;
        }
    """.trimIndent()

    private val textScript = listOf(
        "set -e",
        "export DEBIAN_FRONTEND=noninteractive",
        "echo '[1/4] Conferindo g++ e cmake (instala só na primeira vez)'",
        "if ! command -v g++ >/dev/null 2>&1 || ! command -v cmake >/dev/null 2>&1; then",
        "  apt-get update",
        "  apt-get install -y g++ cmake make",
        "fi",
        "echo '[2/4] Criando o projeto em ~/projetos/ola'",
        "mkdir -p /root/projetos/ola",
        "cd /root/projetos/ola",
        "cat > main.cpp <<'EOF_CPP'",
        mainCpp,
        "EOF_CPP",
        "cat > CMakeLists.txt <<'EOF_CMAKE'",
        cmakeLists,
        "EOF_CMAKE",
        "echo '[3/4] Compilando com o cmake'",
        "cmake -S . -B build",
        "cmake --build build",
        "echo '$RUN_MARKER Rodando o programa'",
        "./build/ola"
    ).joinToString("\n")

    private val graphicsScript = listOf(
        "set -e",
        "export DEBIAN_FRONTEND=noninteractive",
        "echo '[1/4] Conferindo SDL2 e OpenGL (instala só na primeira vez)'",
        "if ! dpkg -s libsdl2-dev libgl-dev >/dev/null 2>&1; then",
        "  apt-get update",
        "  apt-get install -y libsdl2-dev libgl-dev mesa-utils",
        "fi",
        "echo '[2/4] Criando o projeto em ~/projetos/triangulo'",
        "mkdir -p /root/projetos/triangulo",
        "cd /root/projetos/triangulo",
        "cat > main.cpp <<'EOF_CPP'",
        triangleCpp,
        "EOF_CPP",
        "echo '[3/4] Compilando com g++ e SDL2'",
        "g++ -std=c++17 -O2 main.cpp -o triangulo $(sdl2-config --cflags --libs) -lGL",
        "echo '$RUN_MARKER Abrindo a janela (fecha sozinha em 5 segundos)'",
        "export DISPLAY=:1",
        "export XDG_RUNTIME_DIR=/tmp/runtime-pocket",
        "./triangulo"
    ).joinToString("\n")

    /** Exemplo de texto: compila com CMake e roda. */
    fun run(context: Context) = start(context, textScript, graphics = false)

    /** Exemplo gráfico: sobe o servidor X (sem LXQt), compila o triângulo com SDL2 e roda na janela. */
    fun runGraphics(context: Context) = start(context, graphicsScript, graphics = true)

    private fun start(context: Context, script: String, graphics: Boolean) {
        if (_state.value.isBusy()) return
        val app = context.applicationContext
        if (!PocketSession.paths.installedMarker.exists()) {
            _state.value = DevState.Failed("Instale o Debian primeiro.")
            return
        }
        if (PocketSession.updateState.value.isBusy() || HermesSession.state.value.isBusy()) {
            _state.value = DevState.Failed("Espere a atualização ou a instalação do Hermes terminar e tente de novo.")
            return
        }
        synchronized(logLines) { logLines.clear() }
        _state.value = DevState.Running("Preparando")
        PocketSession.startBackgroundService()
        job = scope.launch {
            val program = StringBuilder()
            var inProgram = false
            try {
                if (graphics) {
                    log("[tela] Subindo o servidor X")
                    _state.value = DevState.Running("Subindo a tela")
                    val erro = DesktopSession.serverForApps(app)
                    if (erro != null) {
                        _state.value = DevState.Failed("Não consegui subir a tela:\n$erro")
                        return@launch
                    }
                }
                val code = PocketSession.runner.exec(script, PocketSession.noSeccomp()) { raw ->
                    val line = raw.replace(ansi, "").trimEnd()
                    if (line.isBlank()) return@exec
                    log(line)
                    if (inProgram) {
                        program.appendLine(line)
                    } else if (line.startsWith(RUN_MARKER)) {
                        inProgram = true
                    }
                    _state.value = DevState.Running(line.trim().take(110))
                }
                if (code == 0) {
                    _state.value = DevState.Done(program.toString().trim().ifEmpty { "O programa não imprimiu nada." })
                } else {
                    val tail = logTail(12)
                    _state.value = DevState.Failed(
                        "Terminou com erro (código $code)." + if (tail.isEmpty()) "" else "\n\n$tail"
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = DevState.Failed("${e.javaClass.simpleName}: ${e.message}")
            }
        }
    }

    fun dismiss() {
        if (!_state.value.isBusy()) _state.value = DevState.Idle
    }
}
