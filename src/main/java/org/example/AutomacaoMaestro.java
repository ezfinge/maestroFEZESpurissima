package org.example;

import com.microsoft.playwright.*;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.ScreenshotAnimations;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.SecureRandom;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class AutomacaoMaestro {

    private static final String URL_LOGIN_MAESTRO = "https://maestro.grupomateus.com.br/login";
    private static final String URL_PERFIL_MAESTRO = "https://maestro.grupomateus.com.br/perfil";
    private static final Pattern PADRAO_DATA = Pattern.compile("^\\d{2}/\\d{2}/\\d{4}$");
    private static final Pattern PADRAO_GM = Pattern.compile("\\bGM[A-Z0-9]+\\b", Pattern.CASE_INSENSITIVE);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MAX_TENTATIVAS_SENHA = 5;

    private static final String CARACTERES_ESPECIAIS_SEGUROS = "@#!$";
    private static final String CARACTERES_PROIBIDOS = "%*().&?/^\\~`'\"<>[]{};:,+=";

    public static class SessaoMaestro implements AutoCloseable {
        public final Playwright playwright;
        public final Browser browser;
        public final Page page;
        public final boolean recuperarSenha;

        public SessaoMaestro(Playwright playwright, Browser browser, Page page, boolean recuperarSenha) {
            this.playwright = playwright;
            this.browser = browser;
            this.page = page;
            this.recuperarSenha = recuperarSenha;
        }

        @Override
        public void close() {
            try { browser.close(); } catch (Exception ignored) { }
            try { playwright.close(); } catch (Exception ignored) { }
        }
    }

    public static class ResultadoEtapaMae {
        public final SessaoMaestro sessao;
        public final List<String> opcoesMae;
        public final String erro;

        private ResultadoEtapaMae(SessaoMaestro sessao, List<String> opcoesMae, String erro) {
            this.sessao = sessao;
            this.opcoesMae = opcoesMae;
            this.erro = erro;
        }

        public static ResultadoEtapaMae sucesso(SessaoMaestro sessao, List<String> opcoesMae) {
            return new ResultadoEtapaMae(sessao, opcoesMae, null);
        }

        public static ResultadoEtapaMae falha(String erro) {
            return new ResultadoEtapaMae(null, List.of(), erro);
        }
    }

    public static class ResultadoFinal {
        public final boolean sucesso;
        public final String valorRetorno;
        public final String mensagem;

        private ResultadoFinal(boolean sucesso, String valorRetorno, String mensagem) {
            this.sucesso = sucesso;
            this.valorRetorno = valorRetorno;
            this.mensagem = mensagem;
        }

        public static ResultadoFinal ok(String valorRetorno, String mensagem) {
            return new ResultadoFinal(true, valorRetorno, mensagem);
        }

        public static ResultadoFinal erro(String mensagem) {
            return new ResultadoFinal(false, null, mensagem);
        }
    }

    public static class ResultadoRecuperacaoCompleta {
        public final boolean sucesso;
        public final String mateusId;
        public final String novaSenha;
        public final String mensagem;

        private ResultadoRecuperacaoCompleta(boolean sucesso, String mateusId, String novaSenha, String mensagem) {
            this.sucesso = sucesso;
            this.mateusId = mateusId;
            this.novaSenha = novaSenha;
            this.mensagem = mensagem;
        }

        public static ResultadoRecuperacaoCompleta ok(String mateusId, String novaSenha) {
            return new ResultadoRecuperacaoCompleta(true, mateusId, novaSenha, "Recuperação concluída com sucesso!");
        }

        public static ResultadoRecuperacaoCompleta erro(String mensagem) {
            return new ResultadoRecuperacaoCompleta(false, null, null, mensagem);
        }
    }

    public static class ResultadoQrCode {
        public final boolean sucesso;
        public final String caminhoImagem;
        public final String mensagem;

        private ResultadoQrCode(boolean sucesso, String caminhoImagem, String mensagem) {
            this.sucesso = sucesso;
            this.caminhoImagem = caminhoImagem;
            this.mensagem = mensagem;
        }

        public static ResultadoQrCode ok(String caminhoImagem) {
            return new ResultadoQrCode(true, caminhoImagem, "QR Code obtido com sucesso!");
        }

        public static ResultadoQrCode erro(String mensagem) {
            return new ResultadoQrCode(false, null, mensagem);
        }
    }

    public static boolean dataValida(String data) {
        return data != null && PADRAO_DATA.matcher(data.trim()).matches();
    }

    public static String normalizarCpf(String texto) {
        if (texto == null) return "";
        return texto.replaceAll("\\D+", "");
    }

    public static ResultadoEtapaMae iniciarResgateId(String cpfLimpo, String dataNascimento, String dataAdmissao) {
        return iniciarAteOpcoesMae(false, cpfLimpo, dataNascimento, dataAdmissao);
    }

    public static ResultadoEtapaMae iniciarRecuperacaoSenha(String cpfLimpo, String dataNascimento, String dataAdmissao) {
        return iniciarAteOpcoesMae(true, cpfLimpo, dataNascimento, dataAdmissao);
    }

    private static ResultadoEtapaMae iniciarAteOpcoesMae(
            boolean recuperarSenha,
            String cpfLimpo,
            String dataNascimento,
            String dataAdmissao
    ) {
        Playwright playwright = null;
        Browser browser = null;
        Page ultimaPage = null;
        try {
            playwright = Playwright.create();
            browser = playwright.chromium().launch(
                    new BrowserType.LaunchOptions()
                            .setHeadless(false)
                            .setChannel("chrome")
            );
            Page page = browser.newPage();
            ultimaPage = page;
            page.navigate(URL_LOGIN_MAESTRO, new Page.NavigateOptions().setTimeout(30000));
            page.waitForLoadState();

            if (recuperarSenha) {
                clicarBotaoPorTexto(page, "Não lembro minha senha");
            } else {
                clicarBotaoPorTexto(page, "Não lembro meu Mateus ID");
            }

            selecionarColaboradorClt(page);
            preencherCpf(page, cpfLimpo);
            clicarBotaoPorTexto(page, "Próximo");
            page.waitForTimeout(800);

            if (recuperarSenha) {
                Locator btnPerguntas = page.locator("button:has-text('Perguntas de segurança')").first();
                try {
                    btnPerguntas.waitFor(new Locator.WaitForOptions().setTimeout(3000));
                    if (btnPerguntas.isVisible()) {
                        btnPerguntas.click();
                        page.waitForTimeout(800);
                    }
                } catch (Exception ignored) {
                    // Fluxo atual já avança direto para a confirmação de identidade (datas + mãe)
                }
            }

            preencherDatas(page, dataNascimento, dataAdmissao);
            List<String> opcoesMae = abrirELerOpcoesMae(page);

            if (opcoesMae.isEmpty()) {
                salvarDiagnostico(page, "erro_maestro_opcoes_mae.png");
                String erroTela = extrairMensagemErroVisivel(page);
                browser.close();
                playwright.close();
                return ResultadoEtapaMae.falha(
                        erroTela.isEmpty()
                                ? "Não foi possível carregar as opções do nome da mãe/responsável. Verifique se o CPF e as datas estão corretos."
                                : erroTela
                );
            }

            SessaoMaestro sessao = new SessaoMaestro(playwright, browser, page, recuperarSenha);
            return ResultadoEtapaMae.sucesso(sessao, opcoesMae);
        } catch (Exception e) {
            System.out.println("❌ Erro no fluxo Maestro (" + (recuperarSenha ? "senha" : "ID") + "): " + e.getMessage());
            e.printStackTrace();
            String erroTela = "";
            try {
                if (ultimaPage != null && !ultimaPage.isClosed()) {
                    erroTela = extrairMensagemErroVisivel(ultimaPage);
                    salvarDiagnostico(ultimaPage, "erro_maestro.png");
                }
            } catch (Exception ignored) { }
            try { if (browser != null) browser.close(); } catch (Exception ignored) { }
            try { if (playwright != null) playwright.close(); } catch (Exception ignored) { }
            return ResultadoEtapaMae.falha(
                    !erroTela.isEmpty()
                            ? erroTela
                            : "Falha ao avançar na tela do Maestro (" + (recuperarSenha ? "recuperação de senha" : "resgate de ID") + ")."
            );
        }
    }

    public static ResultadoFinal concluirResgateId(SessaoMaestro sessao, String nomeMaeEscolhido) {
        if (sessao == null) {
            return ResultadoFinal.erro("Sessão do Maestro expirada. Inicie novamente.");
        }
        try (SessaoMaestro s = sessao) {
            Page page = s.page;
            selecionarOpcaoMae(page, nomeMaeEscolhido);
            clicarBotaoPorTexto(page, "Próximo");

            String codigoGm = aguardarCodigoGm(page, 20000);
            if (codigoGm == null || codigoGm.isBlank()) {
                salvarDiagnostico(page, "erro_maestro_gm.png");
                String msgErro = extrairMensagemErroVisivel(page);
                return ResultadoFinal.erro(
                        msgErro.isEmpty()
                                ? "Não foi possível localizar o código GM na tela de confirmação."
                                : msgErro
                );
            }

            return ResultadoFinal.ok(codigoGm.trim().toUpperCase(), "Mateus ID resgatado com sucesso!");
        } catch (Exception e) {
            System.out.println("❌ Erro ao concluir resgate de ID: " + e.getMessage());
            e.printStackTrace();
            return ResultadoFinal.erro("Erro ao concluir o resgate do Mateus ID.");
        }
    }

    public static ResultadoFinal concluirRecuperacaoSenha(SessaoMaestro sessao, String nomeMaeEscolhido) {
        if (sessao == null) {
            return ResultadoFinal.erro("Sessão do Maestro expirada. Inicie novamente.");
        }
        try (SessaoMaestro s = sessao) {
            Page page = s.page;
            selecionarOpcaoMae(page, nomeMaeEscolhido);
            clicarBotaoPorTexto(page, "Próximo");

            Locator campoSenha = page.locator("#senhaUser, input[placeholder*='Insira sua senha' i]").first();
            campoSenha.waitFor(new Locator.WaitForOptions().setTimeout(20000));

            Locator campoConfirma = page.locator("#confirmaSenhaUser, input[placeholder*='Confirme sua senha' i]").first();
            campoConfirma.waitFor(new Locator.WaitForOptions().setTimeout(10000));

            Set<String> senhasTestadas = new HashSet<>();
            String ultimoErro = "";

            for (int tentativa = 1; tentativa <= MAX_TENTATIVAS_SENHA; tentativa++) {
                if (alteracaoSenhaConcluidaNaTela(page)) {
                    String senhaAceita = senhasTestadas.stream().reduce((first, second) -> second).orElse("");
                    return ResultadoFinal.ok(senhaAceita, "Senha do Maestro alterada com sucesso!");
                }

                if (campoSenha.count() == 0 || !campoSenha.isVisible()) {
                    if (alteracaoSenhaConcluidaNaTela(page)) {
                        String senhaAceita = senhasTestadas.stream().reduce((first, second) -> second).orElse("");
                        return ResultadoFinal.ok(senhaAceita, "Senha do Maestro alterada com sucesso!");
                    }
                    break;
                }

                String novaSenha;
                do {
                    novaSenha = gerarSenhaFacilValida();
                } while (!senhasTestadas.add(novaSenha) && senhasTestadas.size() < 50);

                System.out.println("🔐 Tentativa " + tentativa + "/" + MAX_TENTATIVAS_SENHA + " de alterar senha no Maestro...");

                preencherCampoLimpo(page, campoSenha, novaSenha);
                preencherCampoLimpo(page, campoConfirma, novaSenha);

                page.waitForTimeout(400);
                clicarBotaoPorTexto(page, "Alterar senha");

                long fim = System.currentTimeMillis() + 12000;
                boolean recusada = false;
                String erroAtual = "";

                while (System.currentTimeMillis() < fim) {
                    if (alteracaoSenhaConcluidaNaTela(page)) {
                        return ResultadoFinal.ok(novaSenha, "Senha do Maestro alterada com sucesso!");
                    }

                    String erroTela = extrairMensagemErroVisivel(page);
                    if (!erroTela.isEmpty()) {
                        erroAtual = erroTela;
                        recusada = true;
                        break;
                    }
                    page.waitForTimeout(400);
                }

                if (alteracaoSenhaConcluidaNaTela(page)) {
                    return ResultadoFinal.ok(novaSenha, "Senha do Maestro alterada com sucesso!");
                }

                if (recusada) {
                    ultimoErro = erroAtual;
                    System.out.println("⚠️ Senha recusada na tentativa " + tentativa + ": " + erroAtual);
                    page.waitForTimeout(600);
                    continue;
                }

                salvarDiagnostico(page, "aviso_maestro_senha.png");
                return ResultadoFinal.ok(novaSenha, "Senha do Maestro enviada para alteração!");
            }

            salvarDiagnostico(page, "erro_maestro_senha.png");
            return ResultadoFinal.erro(
                    "Não foi possível concluir a alteração após " + MAX_TENTATIVAS_SENHA + " tentativas de nova senha."
                            + (ultimoErro.isEmpty() ? "" : "\nÚltimo aviso: " + ultimoErro)
            );
        } catch (Exception e) {
            System.out.println("❌ Erro ao concluir recuperação de senha: " + e.getMessage());
            e.printStackTrace();
            return ResultadoFinal.erro("Erro ao concluir a recuperação de senha no Maestro.");
        }
    }

    public static ResultadoRecuperacaoCompleta executarRecuperacaoCompleta(
            String cpfLimpo,
            String dataNascimento,
            String dataAdmissao,
            String nomeMaeEscolhido
    ) {
        ResultadoEtapaMae etapaId = iniciarResgateId(cpfLimpo, dataNascimento, dataAdmissao);
        if (etapaId.erro != null || etapaId.sessao == null) {
            return ResultadoRecuperacaoCompleta.erro(
                    etapaId.erro != null ? etapaId.erro : "Não foi possível consultar o Mateus ID no Maestro."
            );
        }

        ResultadoFinal resId = concluirResgateId(etapaId.sessao, nomeMaeEscolhido);
        if (!resId.sucesso || resId.valorRetorno == null || resId.valorRetorno.isBlank()) {
            return ResultadoRecuperacaoCompleta.erro(
                    resId.mensagem != null ? resId.mensagem : "Não foi possível obter o Mateus ID."
            );
        }

        String mateusId = resId.valorRetorno.trim().toUpperCase();

        ResultadoEtapaMae etapaSenha = iniciarRecuperacaoSenha(cpfLimpo, dataNascimento, dataAdmissao);
        if (etapaSenha.erro != null || etapaSenha.sessao == null) {
            return ResultadoRecuperacaoCompleta.erro(
                    "Mateus ID localizado: *" + mateusId + "*\nPorém não foi possível avançar para a troca de senha: "
                            + (etapaSenha.erro != null ? etapaSenha.erro : "erro ao abrir recuperação de senha.")
            );
        }

        ResultadoFinal resSenha = concluirRecuperacaoSenha(etapaSenha.sessao, nomeMaeEscolhido);
        if (!resSenha.sucesso || resSenha.valorRetorno == null || resSenha.valorRetorno.isBlank()) {
            return ResultadoRecuperacaoCompleta.erro(
                    "Mateus ID localizado: *" + mateusId + "*\nPorém não foi possível gerar/alterar a senha: "
                            + (resSenha.mensagem != null ? resSenha.mensagem : "falha ao alterar senha.")
            );
        }

        return ResultadoRecuperacaoCompleta.ok(mateusId, resSenha.valorRetorno.trim());
    }

    public static ResultadoQrCode obterQrCodePerfil(String usuario, String senha, String caminhoSaidaPng) {
        return obterQrCodeDiretoPerfil(usuario, senha, caminhoSaidaPng);
    }

    public static ResultadoQrCode obterQrCodeCestaNatalina(String usuario, String senha, String caminhoSaidaPng) {
        return obterQrCodeDiretoPerfil(usuario, senha, caminhoSaidaPng);
    }

    private static ResultadoQrCode obterQrCodeDiretoPerfil(String usuario, String senha, String caminhoSaidaPng) {
        if (usuario == null || usuario.isBlank() || senha == null || senha.isBlank()) {
            return ResultadoQrCode.erro("Informe o Mateus ID e a senha do Maestro.");
        }

        Playwright playwright = null;
        Browser browser = null;
        try {
            playwright = Playwright.create();
            browser = playwright.chromium().launch(
                    new BrowserType.LaunchOptions()
                            .setHeadless(false)
                            .setChannel("chrome")
            );
            Page page = browser.newPage();
            page.setViewportSize(1280, 800);
            page.navigate(URL_LOGIN_MAESTRO, new Page.NavigateOptions().setTimeout(30000));
            page.waitForLoadState();

            Page paginaLogin = autenticarNoMaestro(page, usuario.trim(), senha);
            paginaLogin.waitForTimeout(2500);

            System.out.println("🌐 Entrando na URL de perfil: " + URL_PERFIL_MAESTRO);
            paginaLogin.navigate(URL_PERFIL_MAESTRO, new Page.NavigateOptions().setTimeout(30000));
            paginaLogin.waitForLoadState();
            paginaLogin.waitForTimeout(1500);

            if (!paginaLogin.url().contains("/perfil")) {
                paginaLogin.navigate(URL_PERFIL_MAESTRO, new Page.NavigateOptions().setTimeout(30000));
                paginaLogin.waitForLoadState();
                paginaLogin.waitForTimeout(1500);
            }

            Locator cardQrCode = aguardarCardQrCode(paginaLogin, 15000);
            if (cardQrCode == null) {
                salvarDiagnostico(paginaLogin, "erro_maestro_qrcode.png");
                String erroTela = extrairMensagemErroVisivel(paginaLogin);
                return ResultadoQrCode.erro(
                        erroTela.isEmpty()
                                ? "Não foi possível localizar o QR Code na tela de Perfil."
                                : erroTela
                );
            }

            capturarElementoOuPagina(paginaLogin, cardQrCode, caminhoSaidaPng);

            Path arquivoGerado = Paths.get(caminhoSaidaPng).toAbsolutePath();
            if (!Files.exists(arquivoGerado) || Files.size(arquivoGerado) == 0) {
                return ResultadoQrCode.erro("A imagem do QR Code não foi gerada em disco.");
            }
            return ResultadoQrCode.ok(arquivoGerado.toString());
        } catch (Exception e) {
            System.out.println("❌ Erro ao obter QR Code do Maestro: " + e.getMessage());
            e.printStackTrace();
            try {
                if (browser != null && !browser.contexts().isEmpty() && !browser.contexts().get(0).pages().isEmpty()) {
                    salvarDiagnostico(browser.contexts().get(0).pages().get(0), "erro_maestro_qrcode_exception.png");
                }
            } catch (Exception ignored) { }
            return ResultadoQrCode.erro("Não foi possível acessar o QR Code no Maestro. Verifique seu login e senha.");
        } finally {
            try { if (browser != null) browser.close(); } catch (Exception ignored) { }
            try { if (playwright != null) playwright.close(); } catch (Exception ignored) { }
        }
    }

    private static void capturarElementoOuPagina(Page page, Locator elemento, String caminhoSaidaPng) {
        Path destino = Paths.get(caminhoSaidaPng).toAbsolutePath();
        try {
            if (destino.getParent() != null) {
                Files.createDirectories(destino.getParent());
            }
            elemento.scrollIntoViewIfNeeded(new Locator.ScrollIntoViewIfNeededOptions().setTimeout(5000));
            page.waitForTimeout(400);
            elemento.screenshot(new Locator.ScreenshotOptions()
                    .setPath(destino)
                    .setAnimations(ScreenshotAnimations.DISABLED)
                    .setTimeout(15000));
        } catch (Exception ex) {
            System.out.println("⚠️ Fallback para screenshot da página: " + ex.getMessage());
            try {
                page.screenshot(new Page.ScreenshotOptions()
                        .setPath(destino)
                        .setAnimations(ScreenshotAnimations.DISABLED)
                        .setTimeout(15000));
            } catch (Exception ignored) { }
        }
    }

    private static Page autenticarNoMaestro(Page page, String usuario, String senha) {
        page.waitForTimeout(800);

        Locator campoSenhaInicial = page.locator("#password, input[name='password'], input[type='password']").first();
        Locator botaoEntrarInicial = page.locator("button:has-text('Entrar')").first();

        if ((campoSenhaInicial.count() == 0 || !campoSenhaInicial.isVisible())
                && botaoEntrarInicial.count() > 0) {
            System.out.println("🖱️ Clicando no botão inicial 'Entrar' na tela de login do Maestro...");
            int paginasAntes = page.context().pages().size();
            botaoEntrarInicial.click(new Locator.ClickOptions().setTimeout(10000));
            page.waitForTimeout(1200);

            Page alvo = page;
            List<Page> paginasAtuais = page.context().pages();
            if (paginasAtuais.size() > paginasAntes) {
                alvo = paginasAtuais.get(paginasAtuais.size() - 1);
            }
            alvo.waitForLoadState();
            alvo.waitForTimeout(800);
            preencherLoginMaestro(alvo, usuario, senha);
            clicarBotaoEntrarMaestro(alvo);
            return alvo;
        }

        preencherLoginMaestro(page, usuario, senha);
        clicarBotaoEntrarMaestro(page);
        return page;
    }

    private static void preencherLoginMaestro(Page page, String usuario, String senha) {
        Locator campoUsuario = page.locator("#username, input[name='username']").first();
        campoUsuario.waitFor(new Locator.WaitForOptions().setTimeout(20000));
        preencherCampoLimpo(page, campoUsuario, usuario);

        Locator campoSenha = page.locator("#password, input[name='password']").first();
        campoSenha.waitFor(new Locator.WaitForOptions().setTimeout(20000));
        preencherCampoLimpo(page, campoSenha, senha);
    }

    private static void clicarBotaoEntrarMaestro(Page page) {
        Locator botao = page.locator(
                "#kc-login, input[type='submit'][value*='Fazer Login' i], input[type='submit'], button[type='submit']"
        ).first();
        botao.waitFor(new Locator.WaitForOptions().setTimeout(15000));
        botao.click();
        page.waitForTimeout(800);
    }

    private static Locator aguardarCardQrCode(Page page, int timeoutMs) {
        long limite = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < limite) {
            try {
                Locator qrSvg = page.locator("svg[width='150'][height='150'], svg[width='150'], svg[height='150']").first();
                if (qrSvg.count() > 0 && qrSvg.isVisible()) {
                    Locator card = qrSvg.locator("xpath=ancestor::div[contains(@class, 'sc-fKMpNL')][1]");
                    if (card.count() > 0 && card.isVisible()) {
                        return card;
                    }
                    return qrSvg;
                }
            } catch (Exception ignored) { }
            page.waitForTimeout(350);
        }
        return null;
    }

    private static boolean alteracaoSenhaConcluidaNaTela(Page page) {
        try {
            String urlAtual = page.url();
            if (urlAtual != null && urlAtual.contains("/login")) {
                return true;
            }
            String corpo = page.locator("body").innerText();
            if (corpo == null) return false;
            String lower = corpo.toLowerCase();
            return lower.contains("redefinição realizada com sucesso")
                    || lower.contains("redefinicao realizada com sucesso")
                    || lower.contains("senha alterada com sucesso")
                    || lower.contains("senha alterada");
        } catch (Exception e) {
            return false;
        }
    }

    private static void preencherCampoLimpo(Page page, Locator campo, String valor) {
        campo.waitFor(new Locator.WaitForOptions().setTimeout(10000));
        campo.click();
        campo.fill("");
        page.keyboard().press("Control+A");
        page.keyboard().press("Backspace");
        campo.fill(valor);
    }

    private static void clicarBotaoPorTexto(Page page, String texto) {
        Pattern padrao = Pattern.compile(Pattern.quote(texto), Pattern.CASE_INSENSITIVE);
        Locator botaoRole = page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(padrao)).first();
        Locator botaoTag = page.locator("button:has-text('" + texto.replace("'", "\\'") + "')").first();
        Locator textoVisivel = page.getByText(padrao).first();

        long limite = System.currentTimeMillis() + 25000;
        while (System.currentTimeMillis() < limite) {
            try {
                if (botaoRole.count() > 0 && botaoRole.isVisible()) {
                    botaoRole.scrollIntoViewIfNeeded();
                    botaoRole.click(new Locator.ClickOptions().setTimeout(8000));
                    page.waitForTimeout(800);
                    return;
                }
                if (botaoTag.count() > 0 && botaoTag.isVisible()) {
                    botaoTag.scrollIntoViewIfNeeded();
                    botaoTag.click(new Locator.ClickOptions().setTimeout(8000));
                    page.waitForTimeout(800);
                    return;
                }
                if (textoVisivel.count() > 0 && textoVisivel.isVisible()) {
                    textoVisivel.scrollIntoViewIfNeeded();
                    textoVisivel.click(new Locator.ClickOptions().setTimeout(8000));
                    page.waitForTimeout(800);
                    return;
                }
            } catch (Exception ignored) { }
            page.waitForTimeout(300);
        }

        botaoTag.waitFor(new Locator.WaitForOptions().setTimeout(2000));
        botaoTag.click();
        page.waitForTimeout(800);
    }

    private static void selecionarColaboradorClt(Page page) {
        Locator seletor = page.locator("button[aria-haspopup], [role='combobox'], input[placeholder*='Selecione uma opção' i]").first();
        seletor.waitFor(new Locator.WaitForOptions().setTimeout(15000));
        seletor.click();
        page.waitForTimeout(600);

        Locator opcaoClt = page.locator("[role='option'][data-value='Colaborador (CLT)'], [role='option']:has-text('Colaborador (CLT)')").first();
        if (opcaoClt.count() > 0) {
            opcaoClt.click();
        } else {
            page.getByText("Colaborador (CLT)", new Page.GetByTextOptions().setExact(false)).last().click();
        }
        page.waitForTimeout(600);
    }

    private static void preencherCpf(Page page, String cpfLimpo) {
        Locator campoCpf = page.locator("#cpf, input[placeholder*='000.000.000-00' i]").first();
        campoCpf.waitFor(new Locator.WaitForOptions().setTimeout(15000));
        campoCpf.click();
        campoCpf.fill("");
        campoCpf.type(cpfLimpo, new Locator.TypeOptions().setDelay(40));
        page.waitForTimeout(500);
    }

    private static void preencherDatas(Page page, String dataNascimento, String dataAdmissao) {
        Locator camposData = page.locator("input[placeholder='00/00/0000']");
        camposData.nth(0).waitFor(new Locator.WaitForOptions().setTimeout(20000));

        String nascLimpa = dataNascimento.replaceAll("\\D+", "");
        String admLimpa = dataAdmissao.replaceAll("\\D+", "");

        camposData.nth(0).click();
        camposData.nth(0).fill("");
        camposData.nth(0).type(nascLimpa, new Locator.TypeOptions().setDelay(35));

        camposData.nth(1).click();
        camposData.nth(1).fill("");
        camposData.nth(1).type(admLimpa, new Locator.TypeOptions().setDelay(35));
        page.waitForTimeout(600);
    }

    private static Locator gatilhoListaMae(Page page) {
        Locator porPlaceholder = page.locator("button:has(input[placeholder*='Selecione uma opção' i]), input[placeholder*='Selecione uma opção' i]").last();
        if (porPlaceholder.count() > 0) {
            return porPlaceholder;
        }
        return page.getByText("Escolha o primeiro nome da mãe ou responsável", new Page.GetByTextOptions().setExact(false))
                .first()
                .locator("xpath=following::button[1]");
    }

    private static List<String> abrirELerOpcoesMae(Page page) {
        Locator gatilho = gatilhoListaMae(page);
        gatilho.waitFor(new Locator.WaitForOptions().setTimeout(15000));
        gatilho.click();
        page.waitForTimeout(800);

        Set<String> unicos = new LinkedHashSet<>();
        for (int passo = 0; passo < 6; passo++) {
            Object raw = page.evaluate(
                    "() => {" +
                            " const itens = Array.from(document.querySelectorAll('[role=\"option\"], [cmdk-item], [data-radix-collection-item]'));" +
                            " if (itens.length > 0) {" +
                            "   return itens.map(el => (el.innerText || '').trim()).filter(Boolean);" +
                            " }" +
                            " const popups = Array.from(document.querySelectorAll('[data-radix-popper-content-wrapper], [role=\"listbox\"], [role=\"dialog\"]'));" +
                            " const textos = [];" +
                            " for (const p of popups) {" +
                            "   const lines = (p.innerText || '').split(/\\r?\\n/).map(s => s.trim()).filter(Boolean);" +
                            "   for (const l of lines) {" +
                            "     if (!/^selecione uma op/i.test(l) && l.length <= 40) textos.push(l);" +
                            "   }" +
                            " }" +
                            " return textos;" +
                            "}"
            );

            int antes = unicos.size();
            if (raw instanceof List<?> lista) {
                for (Object item : lista) {
                    if (item != null) {
                        String s = item.toString().replaceAll("\\s+", " ").trim();
                        if (!s.isEmpty() && !s.equalsIgnoreCase("Selecione uma opção")) {
                            unicos.add(s);
                        }
                    }
                }
            }

            boolean rolou = Boolean.TRUE.equals(page.evaluate(
                    "() => {" +
                            " const box = document.querySelector('[role=\"listbox\"], [data-radix-popper-content-wrapper] div[style*=\"overflow\"], [role=\"dialog\"] div[style*=\"overflow\"]');" +
                            " if (!box) return false;" +
                            " const prev = box.scrollTop;" +
                            " box.scrollTop += 180;" +
                            " return box.scrollTop !== prev;" +
                            "}"
            ));
            if (!rolou && unicos.size() == antes) break;
            page.waitForTimeout(250);
        }

        page.evaluate(
                "() => {" +
                        " const box = document.querySelector('[role=\"listbox\"], [data-radix-popper-content-wrapper] div[style*=\"overflow\"], [role=\"dialog\"] div[style*=\"overflow\"]');" +
                        " if (box) box.scrollTop = 0;" +
                        "}"
        );
        return new ArrayList<>(unicos);
    }

    private static void selecionarOpcaoMae(Page page, String nomeMaeEscolhido) {
        String alvo = nomeMaeEscolhido.trim();

        Locator opcaoRoleExata = page.getByRole(
                AriaRole.OPTION,
                new Page.GetByRoleOptions()
                        .setName(Pattern.compile("^" + Pattern.quote(alvo) + "$", Pattern.CASE_INSENSITIVE))
        ).first();

        if (opcaoRoleExata.count() > 0) {
            opcaoRoleExata.scrollIntoViewIfNeeded();
            opcaoRoleExata.click();
            page.waitForTimeout(500);
            return;
        }

        Locator itemListaExato = page.locator(
                "[role='option'], [cmdk-item], [data-radix-collection-item], [data-radix-popper-content-wrapper] *, [role='listbox'] *"
        ).filter(new Locator.FilterOptions().setHasText(
                Pattern.compile("^\\s*" + Pattern.quote(alvo) + "\\s*$", Pattern.CASE_INSENSITIVE)
        )).last();

        if (itemListaExato.count() > 0) {
            itemListaExato.scrollIntoViewIfNeeded();
            itemListaExato.click();
            page.waitForTimeout(500);
            return;
        }

        Locator textoExato = page.getByText(alvo, new Page.GetByTextOptions().setExact(true)).last();
        textoExato.waitFor(new Locator.WaitForOptions().setTimeout(10000));
        textoExato.scrollIntoViewIfNeeded();
        textoExato.click();
        page.waitForTimeout(500);
    }

    private static String aguardarCodigoGm(Page page, int timeoutMs) {
        long limite = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < limite) {
            try {
                String body = page.locator("body").innerText();
                Matcher m = PADRAO_GM.matcher(body);
                if (m.find()) {
                    return m.group();
                }
            } catch (Exception ignored) { }
            page.waitForTimeout(400);
        }
        return null;
    }

    private static String extrairMensagemErroVisivel(Page page) {
        try {
            Object texto = page.evaluate(
                    "() => {" +
                            " const candidates = Array.from(document.querySelectorAll('[role=\"alert\"], .text-red-500, .text-destructive, p, span, div'));" +
                            " for (const el of candidates) {" +
                            "   const r = el.getBoundingClientRect();" +
                            "   if (r.width === 0 || r.height === 0) continue;" +
                            "   const t = (el.innerText || '').trim();" +
                            "   if (/inválid|incorret|não encontrado|erro|obrigatór|últimas 10|reutilizadas/i.test(t) && t.length < 220) {" +
                            "     return t;" +
                            "   }" +
                            " }" +
                            " return '';" +
                            "}"
            );
            return texto == null ? "" : texto.toString().trim();
        } catch (Exception e) {
            return "";
        }
    }

    public static String gerarSenhaFacilValida() {
        String[] radicais = {"Mateus", "Equipe", "Acesso", "Portal", "Loja", "Turno", "Caixa"};
        String radical = radicais[RANDOM.nextInt(radicais.length)];
        char esp1 = CARACTERES_ESPECIAIS_SEGUROS.charAt(RANDOM.nextInt(CARACTERES_ESPECIAIS_SEGUROS.length()));
        char esp2 = CARACTERES_ESPECIAIS_SEGUROS.charAt(RANDOM.nextInt(CARACTERES_ESPECIAIS_SEGUROS.length()));
        int numero = 1000 + RANDOM.nextInt(8999);
        int sufixo = 10 + RANDOM.nextInt(89);

        String candidata = radical + esp1 + numero + esp2 + sufixo;
        String limpa = sanitizarSenhaSegura(candidata);
        if (limpa.length() < 12) {
            limpa = limpa + "A1";
        }
        return limpa;
    }

    private static String sanitizarSenhaSegura(String senha) {
        if (senha == null) return "";
        StringBuilder sb = new StringBuilder(senha.length());
        for (int i = 0; i < senha.length(); i++) {
            char c = senha.charAt(i);
            if (CARACTERES_PROIBIDOS.indexOf(c) >= 0) {
                continue;
            }
            boolean letraOuNumero = (c >= 'A' && c <= 'Z')
                    || (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9');
            boolean especialPermitido = CARACTERES_ESPECIAIS_SEGUROS.indexOf(c) >= 0;
            if (letraOuNumero || especialPermitido) {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static void salvarDiagnostico(Page page, String arquivo) {
        try {
            page.screenshot(new Page.ScreenshotOptions().setPath(Paths.get(arquivo)));
        } catch (Exception ignored) { }
    }
}
