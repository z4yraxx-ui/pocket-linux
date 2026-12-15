package com.pocketlinux.app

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
 * Protótipo do fluxo de programar: instala g++ e cmake no Debian (só na primeira vez), cria um
 * projeto C++ de exemplo em ~/projetos/ola, compila com o CMake e roda o programa.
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

    private val script = listOf(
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

    fun run() {
        if (_state.value.isBusy()) return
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
