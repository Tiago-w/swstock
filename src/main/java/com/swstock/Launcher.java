package com.swstock;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.logging.Logger;

/**
 * Classe Launcher para contornar restrições do módulo JavaFX ao executar via JAR ou Maven Exec,
 * aplicando também proteções de estabilidade gráfica/acessibilidade (Windows/Linux) e log de falhas.
 */
public class Launcher {

    private static final Logger LOGGER = Logger.getLogger(Launcher.class.getName());
    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss.SSS");

    public static void main(String[] args) {
        configurarEstabilidadeJavaFX();
        instalarLoggerExcecoesNaoTratadas();
        logDiagnostico("SWStock iniciando | OS=" + System.getProperty("os.name")
                + " " + System.getProperty("os.version")
                + " | Java=" + System.getProperty("java.version")
                + " | prism.order=" + System.getProperty("prism.order")
                + " | glass.accessible.force=" + System.getProperty("glass.accessible.force"));
        MainApp.main(args);
    }

    static void configurarEstabilidadeJavaFX() {
        // Desativa hooks agressivos de acessibilidade (WinAccessible/UIA no Windows e ATK no Linux),
        // que são causa conhecida de instabilidade em popups/controles com AnyDesk/touch/leitores.
        if (System.getProperty("glass.accessible.force") == null) {
            System.setProperty("glass.accessible.force", "false");
        }

        // No Windows, usa o pipeline de software do Prism (sw) por padrão para evitar crashes nativos
        // de Direct3D 9 (prism_d3d.dll / drivers de vídeo / AnyDesk).
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win") && System.getProperty("prism.order") == null) {
            System.setProperty("prism.order", "sw");
        }
    }

    private static void instalarLoggerExcecoesNaoTratadas() {
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            throwable.printStackTrace();
            registrarErroEmArquivo(thread != null ? thread.getName() : "desconhecida", throwable);
        });
    }

    /**
     * Resolve uma pasta sempre gravável pelo usuário (mesmo quando instalado em C:\Program Files).
     */
    public static Path resolveWritableLogDirectory() {
        boolean isWindows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        Path dir;
        if (isWindows) {
            String appData = System.getenv("APPDATA");
            if (appData != null && !appData.isBlank()) {
                dir = Path.of(appData, "SWStock");
            } else {
                dir = Path.of(System.getProperty("user.home", "."), "AppData", "Roaming", "SWStock");
            }
        } else {
            dir = Path.of(System.getProperty("user.home", "."), ".swstock");
        }
        try {
            if (!Files.exists(dir)) {
                Files.createDirectories(dir);
            }
            if (Files.isWritable(dir)) {
                return dir;
            }
        } catch (Exception ignored) {
        }
        return Path.of(System.getProperty("java.io.tmpdir", "."));
    }

    /**
     * Registra eventos críticos de diagnóstico no console e em swstock_debug.log na pasta do usuário.
     */
    public static void logDiagnostico(String mensagem) {
        if (mensagem == null) return;
        String linha = "[" + LocalDateTime.now().format(TS_FMT) + "] " + mensagem;
        LOGGER.info(mensagem);
        try {
            File logFile = resolveWritableLogDirectory().resolve("swstock_debug.log").toFile();
            try (PrintWriter pw = new PrintWriter(new FileWriter(logFile, true))) {
                pw.println(linha);
                pw.flush();
            }
        } catch (Exception ignored) {
        }
    }

    static void registrarErroEmArquivo(String threadName, Throwable throwable) {
        if (throwable == null) return;
        File logFile = resolveWritableLogDirectory().resolve("swstock_error.log").toFile();
        try (PrintWriter pw = new PrintWriter(new FileWriter(logFile, true))) {
            pw.println("============================================================");
            pw.println("Data/Hora: " + LocalDateTime.now().format(TS_FMT));
            pw.println("Thread: " + threadName);
            throwable.printStackTrace(pw);
            pw.flush();
        } catch (Exception ignored) {
            // Não propagar erro ao gravar log
        }
    }
}
