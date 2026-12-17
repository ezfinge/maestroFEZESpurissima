package org.example;

import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.concurrent.Executors;

public class App {

    public static final int PORTA_PADRAO = 8080;

    public static void main(String[] args) {
        int porta = resolverPorta(args);

        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(porta), 0);
            server.setExecutor(Executors.newCachedThreadPool());

            ResetMaestroController.registrarRotas(server);

            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                System.out.println("\n🛑 Encerrando servidor Reset Maestro...");
                server.stop(1);
            }));

            server.start();
            System.out.println("==========================================");
            System.out.println("🚀 Reset Maestro Web iniciado!");
            System.out.println("🌐 Acesse: http://localhost:" + porta);
            System.out.println("==========================================");
        } catch (IOException e) {
            System.err.println("❌ Falha ao iniciar o servidor na porta " + porta + ": " + e.getMessage());
            e.printStackTrace();
        }
    }

    private static int resolverPorta(String[] args) {
        if (args != null && args.length > 0) {
            try {
                int p = Integer.parseInt(args[0].trim());
                if (p > 0 && p <= 65535) {
                    return p;
                }
            } catch (NumberFormatException ignored) {
            }
        }

        String envPort = System.getenv("PORT");
        if (envPort != null && !envPort.isBlank()) {
            try {
                int p = Integer.parseInt(envPort.trim());
                if (p > 0 && p <= 65535) {
                    return p;
                }
            } catch (NumberFormatException ignored) {
            }
        }

        return PORTA_PADRAO;
    }
}

//teste 2
