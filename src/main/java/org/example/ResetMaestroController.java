package org.example;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class ResetMaestroController {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static void registrarRotas(HttpServer server) {
        server.createContext("/", new StaticHandler("index.html", "text/html; charset=UTF-8"));
        server.createContext("/reset", new StaticHandler("reset.html", "text/html; charset=UTF-8"));
        server.createContext("/fundo.jpg", new StaticHandler("fundo.jpg", "image/jpeg"));
        server.createContext("/api/maestro/buscar", ResetMaestroController::handleBuscar);
        server.createContext("/api/maestro/opcoes-mae", ResetMaestroController::handleOpcoesMae);
        server.createContext("/api/maestro/executar", ResetMaestroController::handleExecutar);
    }

    private static void handleBuscar(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            enviarJson(exchange, 405, Map.of("erro", "Método não permitido"));
            return;
        }

        String query = exchange.getRequestURI().getRawQuery();
        String cpf = AutomacaoMaestro.normalizarCpf(extrairParametroQuery(query, "cpf"));
        if (cpf.length() != 11) {
            enviarJson(exchange, 400, Map.of("encontrado", false, "erro", "CPF inválido"));
            return;
        }

        RepositorioUsuariosMaestro.RegistroUsuarioMaestro reg = RepositorioUsuariosMaestro.buscarPorCpf(cpf);
        if (reg == null) {
            enviarJson(exchange, 200, Map.of("encontrado", false));
            return;
        }

        Map<String, Object> resposta = new LinkedHashMap<>();
        resposta.put("encontrado", true);
        resposta.put("cpf", reg.cpf);
        resposta.put("nascimento", reg.nascimento);
        resposta.put("admissao", reg.admissao);
        resposta.put("mae", reg.mae);
        resposta.put("mateusId", reg.mateusId);
        resposta.put("ultimaSenha", reg.ultimaSenha);
        enviarJson(exchange, 200, resposta);
    }

    private static void handleOpcoesMae(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            enviarJson(exchange, 405, Map.of("erro", "Método não permitido"));
            return;
        }

        try {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            Map<?, ?> req = GSON.fromJson(body, Map.class);

            String cpf = AutomacaoMaestro.normalizarCpf(valorTexto(req, "cpf"));
            String nascimento = valorTexto(req, "nascimento");
            String admissao = valorTexto(req, "admissao");

            if (cpf.length() != 11 || !AutomacaoMaestro.dataValida(nascimento) || !AutomacaoMaestro.dataValida(admissao)) {
                enviarJson(exchange, 400, Map.of("sucesso", false, "mensagem", "Informe CPF, data de nascimento e data de admissão válidos."));
                return;
            }

            AutomacaoMaestro.ResultadoEtapaMae etapa = AutomacaoMaestro.iniciarRecuperacaoSenha(cpf, nascimento, admissao);
            if (etapa.erro != null || etapa.sessao == null) {
                enviarJson(exchange, 400, Map.of(
                        "sucesso", false,
                        "mensagem", etapa.erro != null ? etapa.erro : "Não foi possível carregar as opções do nome da mãe."
                ));
                return;
            }

            List<String> opcoes = etapa.opcoesMae;
            etapa.sessao.close();

            enviarJson(exchange, 200, Map.of("sucesso", true, "opcoesMae", opcoes));
        } catch (Exception e) {
            e.printStackTrace();
            enviarJson(exchange, 500, Map.of("sucesso", false, "mensagem", "Erro ao consultar opções da mãe: " + e.getMessage()));
        }
    }

    private static void handleExecutar(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            enviarJson(exchange, 405, Map.of("erro", "Método não permitido"));
            return;
        }

        try {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            Map<?, ?> req = GSON.fromJson(body, Map.class);

            String cpf = AutomacaoMaestro.normalizarCpf(valorTexto(req, "cpf"));
            String nascimento = valorTexto(req, "nascimento");
            String admissao = valorTexto(req, "admissao");
            String mae = valorTexto(req, "mae").trim();

            if (cpf.length() != 11 || !AutomacaoMaestro.dataValida(nascimento) || !AutomacaoMaestro.dataValida(admissao)) {
                enviarJson(exchange, 400, Map.of("sucesso", false, "mensagem", "Preencha CPF, data de nascimento e data de admissão corretamente."));
                return;
            }

            if (mae.isEmpty()) {
                AutomacaoMaestro.ResultadoEtapaMae etapa = AutomacaoMaestro.iniciarRecuperacaoSenha(cpf, nascimento, admissao);
                if (etapa.erro != null || etapa.sessao == null) {
                    enviarJson(exchange, 400, Map.of(
                            "sucesso", false,
                            "mensagem", etapa.erro != null ? etapa.erro : "Não foi possível obter as opções do nome da mãe."
                    ));
                    return;
                }
                List<String> opcoes = etapa.opcoesMae;
                etapa.sessao.close();

                enviarJson(exchange, 400, Map.of(
                        "sucesso", false,
                        "mensagem", "Selecione o nome da mãe para continuar.",
                        "opcoesMae", opcoes
                ));
                return;
            }

            AutomacaoMaestro.ResultadoRecuperacaoCompleta res =
                    AutomacaoMaestro.executarRecuperacaoCompleta(cpf, nascimento, admissao, mae);

            if (!res.sucesso) {
                enviarJson(exchange, 400, Map.of(
                        "sucesso", false,
                        "mensagem", res.mensagem != null ? res.mensagem : "Não foi possível concluir o reset no Maestro."
                ));
                return;
            }

            RepositorioUsuariosMaestro.salvarOuAtualizar(
                    cpf,
                    nascimento,
                    admissao,
                    mae,
                    res.mateusId,
                    res.novaSenha
            );

            Map<String, Object> resposta = new LinkedHashMap<>();
            resposta.put("sucesso", true);
            resposta.put("mateusId", res.mateusId);
            resposta.put("novaSenha", res.novaSenha);
            resposta.put("mensagem", res.mensagem);
            enviarJson(exchange, 200, resposta);
        } catch (Exception e) {
            e.printStackTrace();
            enviarJson(exchange, 500, Map.of("sucesso", false, "mensagem", "Erro ao executar reset no Maestro:\n" + e.getMessage()));
        }
    }

    private static String valorTexto(Map<?, ?> map, String chave) {
        if (map == null || !map.containsKey(chave) || map.get(chave) == null) return "";
        return map.get(chave).toString().trim();
    }

    private static String extrairParametroQuery(String query, String chave) {
        if (query == null || query.isBlank()) return "";
        for (String par : query.split("&")) {
            String[] kv = par.split("=", 2);
            if (kv.length == 2 && kv[0].equals(chave)) {
                return URLDecoder.decode(kv[1], StandardCharsets.UTF_8);
            }
        }
        return "";
    }

    private static void enviarJson(HttpExchange exchange, int status, Object corpo) throws IOException {
        byte[] bytes = GSON.toJson(corpo).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static class StaticHandler implements HttpHandler {
        private final String arquivo;
        private final String contentType;

        StaticHandler(String arquivo, String contentType) {
            this.arquivo = arquivo;
            this.contentType = contentType;
        }

        @Override
        public void handle(HttpExchange exchange) throws IOException {
            byte[] bytes = carregarArquivo(arquivo);
            if (bytes == null) {
                String msg = "Arquivo não encontrado: " + arquivo;
                byte[] err = msg.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(404, err.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(err);
                }
                return;
            }
            exchange.getResponseHeaders().set("Content-Type", contentType);
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        }

        private byte[] carregarArquivo(String nome) throws IOException {
            Path caminhoExterno = Paths.get("web", nome);
            if (Files.exists(caminhoExterno)) {
                return Files.readAllBytes(caminhoExterno);
            }
            try (InputStream is = ResetMaestroController.class.getClassLoader().getResourceAsStream("web/" + nome)) {
                if (is != null) {
                    return is.readAllBytes();
                }
            }
            return null;
        }
    }
}
