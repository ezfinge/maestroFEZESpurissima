package org.example;

import com.google.gson.Gson;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;

public class ResetMaestroController {

    private static final Gson GSON = new Gson();
    private static final Object LOCK_AUTOMACAO = new Object();

    private static class RequisicaoEtapa1 {
        String cpf;
        String nascimento;
        String admissao;
    }

    private static class RequisicaoEtapa2 {
        String cpf;
        String nascimento;
        String admissao;
        String mae;
    }

    public static void registrarRotas(HttpServer server) {
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            if ("/".equals(path) || "/index.html".equals(path)) {
                servirHtml(exchange, Paths.get("web", "index.html"));
            } else {
                enviarJson(exchange, 404, Map.of("sucesso", false, "mensagem", "Rota não encontrada."));
            }
        });

        server.createContext("/reset", exchange -> {
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                enviarJson(exchange, 405, Map.of("sucesso", false, "mensagem", "Método não permitido."));
                return;
            }
            servirHtml(exchange, Paths.get("web", "reset.html"));
        });

        server.createContext("/fundo.jpg", exchange -> {
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                enviarJson(exchange, 405, Map.of("sucesso", false, "mensagem", "Método não permitido."));
                return;
            }
            Path arquivo = Paths.get("web", "fundo.jpg");
            if (!Files.exists(arquivo)) {
                enviarJson(exchange, 404, Map.of("sucesso", false, "mensagem", "Imagem de fundo não encontrada."));
                return;
            }
            byte[] bytes = Files.readAllBytes(arquivo);
            exchange.getResponseHeaders().set("Content-Type", "image/jpeg");
            exchange.getResponseHeaders().set("Cache-Control", "no-store");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        server.createContext("/api/maestro/opcoes-mae", exchange -> {
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                enviarJson(exchange, 405, Map.of("sucesso", false, "mensagem", "Método não permitido."));
                return;
            }

            try {
                RequisicaoEtapa1 req = lerJson(exchange, RequisicaoEtapa1.class);
                if (req == null) {
                    enviarJson(exchange, 400, Map.of("sucesso", false, "mensagem", "Corpo da requisição inválido."));
                    return;
                }

                String cpf = AutomacaoMaestro.normalizarCpf(req.cpf != null ? req.cpf : "");
                String nascimento = req.nascimento != null ? req.nascimento.trim() : "";
                String admissao = req.admissao != null ? req.admissao.trim() : "";

                if (cpf.length() != 11) {
                    enviarJson(exchange, 400, Map.of("sucesso", false, "mensagem", "CPF inválido. Digite os 11 números."));
                    return;
                }
                if (!AutomacaoMaestro.dataValida(nascimento)) {
                    enviarJson(exchange, 400, Map.of("sucesso", false, "mensagem", "Data de nascimento inválida (dd/mm/aaaa)."));
                    return;
                }
                if (!AutomacaoMaestro.dataValida(admissao)) {
                    enviarJson(exchange, 400, Map.of("sucesso", false, "mensagem", "Data de admissão inválida (dd/mm/aaaa)."));
                    return;
                }

                AutomacaoMaestro.ResultadoEtapaMae res;
                synchronized (LOCK_AUTOMACAO) {
                    res = AutomacaoMaestro.iniciarResgateId(cpf, nascimento, admissao);
                    if (res.sessao != null) {
                        res.sessao.close();
                    }
                }

                if (res.erro != null || res.opcoesMae == null || res.opcoesMae.isEmpty()) {
                    enviarJson(exchange, 422, Map.of(
                            "sucesso", false,
                            "mensagem", res.erro != null ? res.erro : "Não foi possível obter as opções de nome da mãe."
                    ));
                    return;
                }

                Map<String, Object> resposta = new HashMap<>();
                resposta.put("sucesso", true);
                resposta.put("opcoesMae", res.opcoesMae);
                enviarJson(exchange, 200, resposta);

            } catch (Exception e) {
                enviarJson(exchange, 500, Map.of(
                        "sucesso", false,
                        "mensagem", "Erro ao consultar o Maestro: " + e.getMessage()
                ));
            }
        });

        server.createContext("/api/maestro/executar", exchange -> {
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                enviarJson(exchange, 405, Map.of("sucesso", false, "mensagem", "Método não permitido."));
                return;
            }

            try {
                RequisicaoEtapa2 req = lerJson(exchange, RequisicaoEtapa2.class);
                if (req == null) {
                    enviarJson(exchange, 400, Map.of("sucesso", false, "mensagem", "Corpo da requisição inválido."));
                    return;
                }

                String cpf = AutomacaoMaestro.normalizarCpf(req.cpf != null ? req.cpf : "");
                String nascimento = req.nascimento != null ? req.nascimento.trim() : "";
                String admissao = req.admissao != null ? req.admissao.trim() : "";
                String mae = req.mae != null ? req.mae.trim() : "";

                if (cpf.length() != 11 || !AutomacaoMaestro.dataValida(nascimento)
                        || !AutomacaoMaestro.dataValida(admissao) || mae.isEmpty()) {
                    enviarJson(exchange, 400, Map.of("sucesso", false, "mensagem", "Dados incompletos para executar o reset."));
                    return;
                }

                AutomacaoMaestro.ResultadoRecuperacaoCompleta res;
                synchronized (LOCK_AUTOMACAO) {
                    // Sem salvar em repositório/arquivo: executa e devolve apenas na resposta
                    res = AutomacaoMaestro.executarRecuperacaoCompleta(cpf, nascimento, admissao, mae);
                }

                Map<String, Object> resposta = new HashMap<>();
                resposta.put("sucesso", res.sucesso);
                if (res.sucesso) {
                    resposta.put("mateusId", res.mateusId);
                    resposta.put("novaSenha", res.novaSenha);
                    enviarJson(exchange, 200, resposta);
                } else {
                    resposta.put("mensagem", res.mensagem != null ? res.mensagem : "Falha ao resetar o Maestro.");
                    enviarJson(exchange, 422, resposta);
                }

            } catch (Exception e) {
                enviarJson(exchange, 500, Map.of(
                        "sucesso", false,
                        "mensagem", "Erro ao executar reset no Maestro: " + e.getMessage()
                ));
            }
        });
    }

    private static void servirHtml(HttpExchange exchange, Path arquivo) throws IOException {
        if (!Files.exists(arquivo)) {
            byte[] msg = ("HTML não encontrado em: " + arquivo.toAbsolutePath()).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
            exchange.sendResponseHeaders(404, msg.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(msg);
            }
            return;
        }

        byte[] bytes = Files.readAllBytes(arquivo);
        exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static <T> T lerJson(HttpExchange exchange, Class<T> clazz) throws IOException {
        try (InputStream is = exchange.getRequestBody()) {
            String json = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            return GSON.fromJson(json, clazz);
        }
    }

    private static void enviarJson(HttpExchange exchange, int status, Object obj) throws IOException {
        byte[] bytes = GSON.toJson(obj).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}