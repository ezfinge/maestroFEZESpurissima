package org.example;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public class RepositorioUsuariosMaestro {

    private static final Path ARQUIVO_JSON = Paths.get("dados_usuarios_maestro.json");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type TIPO_LISTA = new TypeToken<List<RegistroUsuarioMaestro>>() {}.getType();
    private static final Object LOCK_ARQUIVO = new Object();

    public static class RegistroUsuarioMaestro {
        public String cpf;
        public String nascimento;
        public String admissao;
        public String mae;
        public String mateusId;
        public String ultimaSenha;
        public String atualizadoEm;
    }

    public static RegistroUsuarioMaestro buscarPorCpf(String cpf) {
        if (cpf == null || cpf.isBlank()) {
            return null;
        }
        String cpfNormalizado = AutomacaoMaestro.normalizarCpf(cpf);
        synchronized (LOCK_ARQUIVO) {
            for (RegistroUsuarioMaestro item : carregarTodos()) {
                if (cpfNormalizado.equals(item.cpf)) {
                    return item;
                }
            }
        }
        return null;
    }

    public static void salvarOuAtualizar(
            String cpf,
            String nascimento,
            String admissao,
            String mae,
            String mateusId,
            String ultimaSenha
    ) {
        String cpfNormalizado = AutomacaoMaestro.normalizarCpf(cpf != null ? cpf : "");
        synchronized (LOCK_ARQUIVO) {
            List<RegistroUsuarioMaestro> registros = carregarTodos();

            RegistroUsuarioMaestro alvo = null;
            for (RegistroUsuarioMaestro item : registros) {
                if (!cpfNormalizado.isEmpty() && cpfNormalizado.equals(item.cpf)) {
                    alvo = item;
                    break;
                }
            }

            if (alvo == null) {
                alvo = new RegistroUsuarioMaestro();
                alvo.cpf = cpfNormalizado;
                registros.add(alvo);
            }

            if (nascimento != null && !nascimento.isBlank()) {
                alvo.nascimento = nascimento;
            }
            if (admissao != null && !admissao.isBlank()) {
                alvo.admissao = admissao;
            }
            if (mae != null && !mae.isBlank()) {
                alvo.mae = mae;
            }
            if (mateusId != null && !mateusId.isBlank()) {
                alvo.mateusId = mateusId;
            }
            if (ultimaSenha != null && !ultimaSenha.isBlank()) {
                alvo.ultimaSenha = ultimaSenha;
            }
            alvo.atualizadoEm = Instant.now().toString();

            persistir(registros);
        }
    }

    public static List<RegistroUsuarioMaestro> carregarTodos() {
        if (!Files.exists(ARQUIVO_JSON)) {
            return new ArrayList<>();
        }
        try {
            String conteudo = Files.readString(ARQUIVO_JSON, StandardCharsets.UTF_8);
            if (conteudo == null || conteudo.isBlank()) {
                return new ArrayList<>();
            }
            com.google.gson.JsonElement elemento = com.google.gson.JsonParser.parseString(conteudo);
            if (elemento.isJsonArray()) {
                List<RegistroUsuarioMaestro> lista = GSON.fromJson(elemento, TIPO_LISTA);
                return lista != null ? lista : new ArrayList<>();
            }
            if (elemento.isJsonPrimitive() && elemento.getAsJsonPrimitive().isString()) {
                String interno = elemento.getAsString().trim();
                if (interno.startsWith("[")) {
                    List<RegistroUsuarioMaestro> lista = GSON.fromJson(interno, TIPO_LISTA);
                    return lista != null ? lista : new ArrayList<>();
                }
            }
            return new ArrayList<>();
        } catch (Exception e) {
            System.err.println("⚠️ Erro ao ler " + ARQUIVO_JSON + ": " + e.getMessage());
            return new ArrayList<>();
        }
    }

    private static void persistir(List<RegistroUsuarioMaestro> registros) {
        try {
            Path pai = ARQUIVO_JSON.toAbsolutePath().getParent();
            if (pai != null && !Files.exists(pai)) {
                Files.createDirectories(pai);
            }
            String json = GSON.toJson(registros);
            Files.writeString(ARQUIVO_JSON, json, StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("⚠️ Erro ao salvar " + ARQUIVO_JSON + ": " + e.getMessage());
        }
    }
}