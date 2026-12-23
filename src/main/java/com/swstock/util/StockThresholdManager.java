package com.swstock.util;

import com.swstock.MainApp;
import com.swstock.database.ConfiguracaoDAO;
import com.swstock.database.ProdutoCorDAO;
import com.swstock.database.ProdutoDAO;
import com.swstock.model.Produto;
import com.swstock.model.ProdutoCor;
import com.swstock.model.ProdutoSubcategoria;
import javafx.application.Platform;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.stage.WindowEvent;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Gerenciador centralizado dos limites de cores de quantidade em estoque (Verde / Laranja / Vermelho).
 * Persiste no SQLite via {@link ConfiguracaoDAO} o padrão global independente para os níveis Bom (verde),
 * Baixo (laranja) e Ruim (vermelho), resolve limites individuais por {@link Produto} e por {@link ProdutoCor},
 * e avalia produtos com múltiplas cores/variações cor por cor (evitando que a soma total mascare cores zeradas ou baixas).
 */
public class StockThresholdManager {

    private static final Logger LOGGER = Logger.getLogger(StockThresholdManager.class.getName());

    public static final String CONFIG_KEY_LIMITE_ESTOQUE_BOM = "estoque_limite_bom";
    public static final String CONFIG_KEY_LIMITE_ESTOQUE_BAIXO = "estoque_limite_baixo";
    public static final String CONFIG_KEY_LIMITE_ESTOQUE_RUIM = "estoque_limite_ruim";
    public static final int DEFAULT_LIMITE_ESTOQUE_BOM = 6;
    public static final int DEFAULT_LIMITE_ESTOQUE_BAIXO = 5;
    public static final int DEFAULT_LIMITE_ESTOQUE_RUIM = 0;
    private static final int MAX_LIMITE = 999_999;

    public enum EscopoAplicacaoPadrao {
        APENAS_SEM_VALORES_SETADOS,
        TODOS_PRODUTOS
    }

    public enum NivelEstoque {
        BOM,
        BAIXO,
        RUIM
    }

    /**
     * Resultado consolidado da avaliação de estoque de um produto.
     * Para produtos com cores/subcategorias, avalia cada cor/variação individualmente
     * para que cores zeradas ou com pouco estoque sejam sinalizadas mesmo quando a soma total é alta.
     */
    public record ResumoEstoqueProduto(
            NivelEstoque nivelGeral,
            boolean avaliadoPorVariacoes,
            int totalVariacoes,
            int variacoesBoas,
            int variacoesBaixas,
            int variacoesRuins,
            List<String> detalhesRuins,
            List<String> detalhesBaixas
    ) {
        public String getBadgeStyleClass() {
            return switch (nivelGeral) {
                case RUIM -> "badge-stock-empty";
                case BAIXO -> "badge-stock-low";
                case BOM -> "badge-stock-ok";
            };
        }

        public String getCorTexto() {
            return switch (nivelGeral) {
                case RUIM -> "#DC2626";
                case BAIXO -> "#C2410C";
                case BOM -> "#16A34A";
            };
        }

        public String formatarTextoBadge(int qtdTotal) {
            if (!avaliadoPorVariacoes || totalVariacoes <= 0) {
                return qtdTotal + " un.";
            }
            if (variacoesRuins > 0) {
                return qtdTotal + " un. (" + variacoesRuins + (variacoesRuins == 1 ? " ruim)" : " ruins)");
            }
            if (variacoesBaixas > 0) {
                return qtdTotal + " un. (" + variacoesBaixas + (variacoesBaixas == 1 ? " baixa)" : " baixas)");
            }
            return qtdTotal + " un.";
        }

        public String formatarTooltip(Produto produto, StockThresholdManager manager) {
            if (!avaliadoPorVariacoes || totalVariacoes <= 0) {
                int r = manager.getLimiteRuimEfetivo(produto);
                int b = manager.getLimiteBaixoEfetivo(produto);
                int g = manager.getLimiteBomEfetivo(produto);
                String origem = (produto != null && produto.hasLimiteEstoquePersonalizado())
                        ? "Limite próprio: "
                        : "Padrão global: ";
                return origem + formatarResumoLimites(r, b, g);
            }

            StringBuilder sb = new StringBuilder();
            sb.append("Avaliado individualmente por cor/variação (").append(totalVariacoes).append(" no total):\n");
            if (variacoesRuins > 0) {
                sb.append("• Vermelho / Ruim (").append(variacoesRuins).append("): ");
                anexarAmostra(sb, detalhesRuins, 6);
                sb.append("\n");
            }
            if (variacoesBaixas > 0) {
                sb.append("• Laranja / Baixo (").append(variacoesBaixas).append("): ");
                anexarAmostra(sb, detalhesBaixas, 6);
                sb.append("\n");
            }
            sb.append("• Verde / Bom: ").append(variacoesBoas)
                    .append(variacoesBoas == 1 ? " variação" : " variações");
            return sb.toString();
        }

        private static void anexarAmostra(StringBuilder sb, List<String> itens, int limite) {
            if (itens == null || itens.isEmpty()) return;
            int mostrar = Math.min(limite, itens.size());
            for (int i = 0; i < mostrar; i++) {
                if (i > 0) sb.append(", ");
                sb.append(itens.get(i));
            }
            if (itens.size() > limite) {
                sb.append(" (+").append(itens.size() - limite).append(")");
            }
        }
    }

    private static final StockThresholdManager INSTANCE = new StockThresholdManager();

    private ConfiguracaoDAO configuracaoDAO;
    private volatile int cachedLimiteBom = DEFAULT_LIMITE_ESTOQUE_BOM;
    private volatile int cachedLimite = DEFAULT_LIMITE_ESTOQUE_BAIXO;
    private volatile int cachedLimiteRuim = DEFAULT_LIMITE_ESTOQUE_RUIM;
    private volatile boolean carregadoDoBanco = false;
    private final IntegerProperty limiteBomProperty = new SimpleIntegerProperty(DEFAULT_LIMITE_ESTOQUE_BOM);
    private final IntegerProperty limiteProperty = new SimpleIntegerProperty(DEFAULT_LIMITE_ESTOQUE_BAIXO);
    private final IntegerProperty limiteRuimProperty = new SimpleIntegerProperty(DEFAULT_LIMITE_ESTOQUE_RUIM);
    private final IntegerProperty versaoLimitesProperty = new SimpleIntegerProperty(0);

    private StockThresholdManager() {
        this.configuracaoDAO = null;
    }

    /**
     * Construtor isolado para testes unitários.
     */
    public StockThresholdManager(ConfiguracaoDAO configuracaoDAO) {
        this.configuracaoDAO = configuracaoDAO;
        recarregarDoBanco();
    }

    public static StockThresholdManager getInstance() {
        return INSTANCE;
    }

    private ConfiguracaoDAO getConfiguracaoDAO() {
        if (configuracaoDAO == null) {
            configuracaoDAO = new ConfiguracaoDAO();
        }
        return configuracaoDAO;
    }

    /**
     * Recarrega do SQLite os limites padrão configurados (Ruim / Vermelho, Baixo / Laranja e Bom / Verde).
     */
    public synchronized void recarregarDoBanco() {
        int valorBaixo = DEFAULT_LIMITE_ESTOQUE_BAIXO;
        int valorRuim = DEFAULT_LIMITE_ESTOQUE_RUIM;
        Integer valorBomLido = null;
        try {
            String rawBaixo = getConfiguracaoDAO().getValor(CONFIG_KEY_LIMITE_ESTOQUE_BAIXO, null);
            if (rawBaixo != null && !rawBaixo.trim().isEmpty()) {
                valorBaixo = sanitizarLimite(Integer.parseInt(rawBaixo.trim()));
            }
        } catch (Exception e) {
            LOGGER.log(Level.FINE, "Usando limite padrão de estoque baixo (" + DEFAULT_LIMITE_ESTOQUE_BAIXO + ").", e);
        }
        try {
            String rawRuim = getConfiguracaoDAO().getValor(CONFIG_KEY_LIMITE_ESTOQUE_RUIM, null);
            if (rawRuim != null && !rawRuim.trim().isEmpty()) {
                valorRuim = sanitizarLimite(Integer.parseInt(rawRuim.trim()));
            }
        } catch (Exception e) {
            LOGGER.log(Level.FINE, "Usando limite padrão de estoque ruim (" + DEFAULT_LIMITE_ESTOQUE_RUIM + ").", e);
        }
        try {
            String rawBom = getConfiguracaoDAO().getValor(CONFIG_KEY_LIMITE_ESTOQUE_BOM, null);
            if (rawBom != null && !rawBom.trim().isEmpty()) {
                valorBomLido = sanitizarLimite(Integer.parseInt(rawBom.trim()));
            }
        } catch (Exception e) {
            LOGGER.log(Level.FINE, "Usando limite padrão de estoque bom.", e);
        }
        if (valorBaixo < valorRuim) {
            valorBaixo = valorRuim;
        }
        int valorBom = valorBomLido != null ? Math.max(valorBaixo + 1, valorBomLido) : (valorBaixo + 1);
        this.cachedLimiteRuim = valorRuim;
        this.cachedLimite = valorBaixo;
        this.cachedLimiteBom = valorBom;
        this.carregadoDoBanco = true;
        notificarPropertiesNaFxThread(valorRuim, valorBaixo, valorBom);
    }

    private void ensureLoaded() {
        if (!carregadoDoBanco) {
            recarregarDoBanco();
        }
    }

    /**
     * Retorna a quantidade máxima padrão considerada "estoque baixo" (laranja).
     */
    public int getLimiteEstoqueBaixo() {
        ensureLoaded();
        return cachedLimite;
    }

    /**
     * Retorna a quantidade máxima padrão considerada "estoque ruim" (vermelho).
     */
    public int getLimiteEstoqueRuim() {
        ensureLoaded();
        return cachedLimiteRuim;
    }

    /**
     * Retorna a quantidade mínima padrão considerada "estoque bom" (verde).
     */
    public int getLimiteEstoqueBom() {
        ensureLoaded();
        return cachedLimiteBom;
    }

    /**
     * Salva um novo limite padrão de estoque baixo (laranja) no SQLite e ajusta Bom para baixo + 1 (compatibilidade legada).
     */
    public synchronized void setLimiteEstoqueBaixo(int novoLimite) {
        ensureLoaded();
        int sanitizadoBaixo = sanitizarLimite(novoLimite);
        int sanitizadoRuim = Math.min(cachedLimiteRuim, sanitizadoBaixo);
        setLimitesPadrao(sanitizadoRuim, sanitizadoBaixo, sanitizadoBaixo + 1);
    }

    /**
     * Salva um novo limite padrão de estoque ruim (vermelho) no SQLite.
     */
    public synchronized void setLimiteEstoqueRuim(int novoLimiteRuim) {
        ensureLoaded();
        int sanitizadoRuim = sanitizarLimite(novoLimiteRuim);
        int sanitizadoBaixo = Math.max(cachedLimite, sanitizadoRuim);
        int sanitizadoBom = Math.max(cachedLimiteBom, sanitizadoBaixo + 1);
        setLimitesPadrao(sanitizadoRuim, sanitizadoBaixo, sanitizadoBom);
    }

    /**
     * Salva um novo limite padrão de estoque bom (verde) no SQLite.
     */
    public synchronized void setLimiteEstoqueBom(int novoLimiteBom) {
        ensureLoaded();
        int sanitizadoBom = Math.max(cachedLimite + 1, sanitizarLimite(novoLimiteBom));
        setLimitesPadrao(cachedLimiteRuim, cachedLimite, sanitizadoBom);
    }

    /**
     * Compatibilidade: define Ruim e Baixo com Bom = Baixo + 1.
     */
    public synchronized void setLimitesPadrao(int novoLimiteRuim, int novoLimiteBaixo) {
        int sanitizadoRuim = sanitizarLimite(novoLimiteRuim);
        int sanitizadoBaixo = Math.max(sanitizadoRuim, sanitizarLimite(novoLimiteBaixo));
        setLimitesPadrao(sanitizadoRuim, sanitizadoBaixo, sanitizadoBaixo + 1);
    }

    /**
     * Salva os 3 limites globais padrão independentes (Ruim / Vermelho, Baixo / Laranja e Bom / Verde).
     * Regra: 0 <= limiteRuim <= limiteBaixo < limiteBom.
     */
    public synchronized void setLimitesPadrao(int novoLimiteRuim, int novoLimiteBaixo, int novoLimiteBom) {
        int sanitizadoRuim = sanitizarLimite(novoLimiteRuim);
        int sanitizadoBaixo = Math.max(sanitizadoRuim, sanitizarLimite(novoLimiteBaixo));
        int sanitizadoBom = Math.max(sanitizadoBaixo + 1, sanitizarLimite(novoLimiteBom));
        getConfiguracaoDAO().setValor(CONFIG_KEY_LIMITE_ESTOQUE_RUIM, String.valueOf(sanitizadoRuim));
        getConfiguracaoDAO().setValor(CONFIG_KEY_LIMITE_ESTOQUE_BAIXO, String.valueOf(sanitizadoBaixo));
        getConfiguracaoDAO().setValor(CONFIG_KEY_LIMITE_ESTOQUE_BOM, String.valueOf(sanitizadoBom));
        this.cachedLimiteRuim = sanitizadoRuim;
        this.cachedLimite = sanitizadoBaixo;
        this.cachedLimiteBom = sanitizadoBom;
        this.carregadoDoBanco = true;
        notificarPropertiesNaFxThread(sanitizadoRuim, sanitizadoBaixo, sanitizadoBom);
    }

    /**
     * Compatibilidade (2 limites): aplica padrão global e opcionalmente reseta produtos e cores personalizados.
     */
    public synchronized int aplicarPadraoProdutos(int novoLimiteRuim, int novoLimiteBaixo,
                                                  boolean aplicarParaTodos, ProdutoDAO produtoDAO) throws SQLException {
        int r = sanitizarLimite(novoLimiteRuim);
        int b = Math.max(r, sanitizarLimite(novoLimiteBaixo));
        ProdutoCorDAO corDAO = produtoDAO != null && produtoDAO.getDatabaseManager() != null
                ? new ProdutoCorDAO(produtoDAO.getDatabaseManager())
                : null;
        return aplicarPadraoProdutos(r, b, b + 1, aplicarParaTodos, produtoDAO, corDAO);
    }

    /**
     * Aplica o novo padrão global de limites (Ruim, Baixo e Bom) e, conforme o escopo escolhido:
     * - {@code aplicarParaTodos == false}: altera apenas o padrão global (mantém intactos os produtos e cores
     *   que já possuem valores próprios setados).
     * - {@code aplicarParaTodos == true}: altera o padrão global e limpa os limites individuais de todos os
     *   produtos e de todas as cores para que todos sigam o novo padrão.
     */
    public synchronized int aplicarPadraoProdutos(int novoLimiteRuim, int novoLimiteBaixo, int novoLimiteBom,
                                                  boolean aplicarParaTodos,
                                                  ProdutoDAO produtoDAO, ProdutoCorDAO produtoCorDAO) throws SQLException {
        setLimitesPadrao(novoLimiteRuim, novoLimiteBaixo, novoLimiteBom);
        int resetados = 0;
        if (aplicarParaTodos) {
            ProdutoDAO pDao = produtoDAO != null ? produtoDAO : new ProdutoDAO();
            ProdutoCorDAO cDao = produtoCorDAO != null
                    ? produtoCorDAO
                    : new ProdutoCorDAO(pDao.getDatabaseManager());
            resetados += pDao.limparLimitesPersonalizadosTodosProdutos();
            resetados += cDao.limparLimitesPersonalizadosTodasCores();
            incrementarVersaoNaFxThread();
        }
        return resetados;
    }

    public IntegerProperty limiteEstoqueBomProperty() {
        ensureLoaded();
        return limiteBomProperty;
    }

    public IntegerProperty limiteEstoqueBaixoProperty() {
        ensureLoaded();
        return limiteProperty;
    }

    public IntegerProperty limiteEstoqueRuimProperty() {
        ensureLoaded();
        return limiteRuimProperty;
    }

    public IntegerProperty versaoLimitesProperty() {
        ensureLoaded();
        return versaoLimitesProperty;
    }

    public static int sanitizarLimite(int valor) {
        if (valor < 0) return 0;
        if (valor > MAX_LIMITE) return MAX_LIMITE;
        return valor;
    }

    // --- Resolução efetiva por produto e por cor (Cor -> Produto -> Padrão Global) ---

    public int getLimiteRuimEfetivo(Produto produto) {
        if (produto != null && produto.hasLimiteEstoquePersonalizado()) {
            return produto.getLimiteEstoqueRuim() != null
                    ? sanitizarLimite(produto.getLimiteEstoqueRuim())
                    : getLimiteEstoqueRuim();
        }
        return getLimiteEstoqueRuim();
    }

    public int getLimiteBaixoEfetivo(Produto produto) {
        int ruim = getLimiteRuimEfetivo(produto);
        int baixo;
        if (produto != null && produto.hasLimiteEstoquePersonalizado()) {
            baixo = produto.getLimiteEstoqueBaixo() != null
                    ? sanitizarLimite(produto.getLimiteEstoqueBaixo())
                    : getLimiteEstoqueBaixo();
        } else {
            baixo = getLimiteEstoqueBaixo();
        }
        return Math.max(ruim, baixo);
    }

    public int getLimiteBomEfetivo(Produto produto) {
        int baixo = getLimiteBaixoEfetivo(produto);
        if (produto != null && produto.hasLimiteEstoquePersonalizado()) {
            if (produto.getLimiteEstoqueBom() != null) {
                return Math.max(baixo + 1, sanitizarLimite(produto.getLimiteEstoqueBom()));
            }
            return baixo + 1;
        }
        return Math.max(baixo + 1, getLimiteEstoqueBom());
    }

    public int getLimiteRuimEfetivo(ProdutoCor cor, Produto produto) {
        if (cor != null && cor.hasLimiteEstoquePersonalizado()) {
            return cor.getLimiteEstoqueRuim() != null
                    ? sanitizarLimite(cor.getLimiteEstoqueRuim())
                    : getLimiteRuimEfetivo(produto);
        }
        return getLimiteRuimEfetivo(produto);
    }

    public int getLimiteBaixoEfetivo(ProdutoCor cor, Produto produto) {
        int ruim = getLimiteRuimEfetivo(cor, produto);
        int baixo;
        if (cor != null && cor.hasLimiteEstoquePersonalizado()) {
            baixo = cor.getLimiteEstoqueBaixo() != null
                    ? sanitizarLimite(cor.getLimiteEstoqueBaixo())
                    : getLimiteBaixoEfetivo(produto);
        } else {
            baixo = getLimiteBaixoEfetivo(produto);
        }
        return Math.max(ruim, baixo);
    }

    public int getLimiteBomEfetivo(ProdutoCor cor, Produto produto) {
        int baixo = getLimiteBaixoEfetivo(cor, produto);
        if (cor != null && cor.hasLimiteEstoquePersonalizado()) {
            if (cor.getLimiteEstoqueBom() != null) {
                return Math.max(baixo + 1, sanitizarLimite(cor.getLimiteEstoqueBom()));
            }
            return baixo + 1;
        }
        return Math.max(baixo + 1, getLimiteBomEfetivo(produto));
    }

    // --- Classificação unificada (Verde / Laranja / Vermelho) ---

    public static NivelEstoque getNivelEstoqueParaLimites(int quantidade, int limiteRuim, int limiteBaixo, int limiteBom) {
        int r = sanitizarLimite(limiteRuim);
        int b = Math.max(r, sanitizarLimite(limiteBaixo));
        int g = Math.max(b + 1, sanitizarLimite(limiteBom));
        if (quantidade <= r) {
            return NivelEstoque.RUIM;
        }
        if (quantidade >= g) {
            return NivelEstoque.BOM;
        }
        return NivelEstoque.BAIXO;
    }

    /**
     * Avalia um produto levando em conta suas cores e subcategorias individualmente.
     * - Se o produto possui cores (ex: Spray com 25 cores), cada cor é avaliada com sua própria quantidade
     *   e seus próprios limites (ou os limites do produto / padrão global).
     * - Se alguma cor estiver Vermelha (Ruim), o produto é sinalizado como RUIM.
     * - Se nenhuma for Vermelha, mas alguma for Laranja (Baixo), o produto é sinalizado como BAIXO.
     * - Se todas estiverem Verdes (Bom), o produto é BOM.
     * - Se o produto não tem cores nem subcategorias, avalia a quantidade direta do produto.
     */
    public ResumoEstoqueProduto avaliarProduto(Produto produto, List<ProdutoCor> cores, List<ProdutoSubcategoria> subcategorias) {
        List<ProdutoCor> listaCores = cores != null ? cores : List.of();
        List<ProdutoSubcategoria> listaSubs = subcategorias != null ? subcategorias : List.of();

        Set<Integer> subIdsComCores = new HashSet<>();
        for (ProdutoCor c : listaCores) {
            if (c != null && c.getSubcategoriaId() != null) {
                subIdsComCores.add(c.getSubcategoriaId());
            }
        }

        List<ProdutoSubcategoria> subsSemCores = new ArrayList<>();
        for (ProdutoSubcategoria s : listaSubs) {
            if (s != null && (s.getId() == null || !subIdsComCores.contains(s.getId()))) {
                subsSemCores.add(s);
            }
        }

        int totalVariacoes = listaCores.size() + subsSemCores.size();
        if (totalVariacoes == 0) {
            int qtd = produto != null && produto.getQuantidade() != null ? produto.getQuantidade() : 0;
            NivelEstoque nivel = getNivelEstoqueParaLimites(
                    qtd,
                    getLimiteRuimEfetivo(produto),
                    getLimiteBaixoEfetivo(produto),
                    getLimiteBomEfetivo(produto));
            return new ResumoEstoqueProduto(
                    nivel,
                    false,
                    0,
                    nivel == NivelEstoque.BOM ? 1 : 0,
                    nivel == NivelEstoque.BAIXO ? 1 : 0,
                    nivel == NivelEstoque.RUIM ? 1 : 0,
                    List.of(),
                    List.of());
        }

        int boas = 0;
        int baixas = 0;
        int ruins = 0;
        List<String> detalhesRuins = new ArrayList<>();
        List<String> detalhesBaixas = new ArrayList<>();

        for (ProdutoCor cor : listaCores) {
            if (cor == null) continue;
            int qtdCor = cor.getQuantidade() != null ? cor.getQuantidade() : 0;
            NivelEstoque nivel = getNivelEstoqueParaLimites(
                    qtdCor,
                    getLimiteRuimEfetivo(cor, produto),
                    getLimiteBaixoEfetivo(cor, produto),
                    getLimiteBomEfetivo(cor, produto));
            String rotulo = formatarRotuloCor(cor) + " (" + qtdCor + " un.)";
            switch (nivel) {
                case RUIM -> {
                    ruins++;
                    detalhesRuins.add(rotulo);
                }
                case BAIXO -> {
                    baixas++;
                    detalhesBaixas.add(rotulo);
                }
                case BOM -> boas++;
            }
        }

        int limRuimProd = getLimiteRuimEfetivo(produto);
        int limBaixoProd = getLimiteBaixoEfetivo(produto);
        int limBomProd = getLimiteBomEfetivo(produto);
        for (ProdutoSubcategoria sub : subsSemCores) {
            int qtdSub = sub.getQuantidade();
            NivelEstoque nivel = getNivelEstoqueParaLimites(qtdSub, limRuimProd, limBaixoProd, limBomProd);
            String rotulo = sub.getNomeSubcategoria() + " (" + qtdSub + " un.)";
            switch (nivel) {
                case RUIM -> {
                    ruins++;
                    detalhesRuins.add(rotulo);
                }
                case BAIXO -> {
                    baixas++;
                    detalhesBaixas.add(rotulo);
                }
                case BOM -> boas++;
            }
        }

        NivelEstoque nivelGeral = ruins > 0
                ? NivelEstoque.RUIM
                : (baixas > 0 ? NivelEstoque.BAIXO : NivelEstoque.BOM);

        return new ResumoEstoqueProduto(
                nivelGeral,
                true,
                totalVariacoes,
                boas,
                baixas,
                ruins,
                detalhesRuins,
                detalhesBaixas);
    }

    private static String formatarRotuloCor(ProdutoCor cor) {
        if (cor == null) return "";
        if (cor.getNomeSubcategoria() != null && !cor.getNomeSubcategoria().isBlank()) {
            return cor.getNomeCor() + " - " + cor.getNomeSubcategoria();
        }
        return cor.getNomeCor();
    }

    // --- Badges, cores de texto e rótulos ---

    public String getBadgeStyleClass(int quantidade) {
        return getBadgeStyleClassParaLimites(quantidade, getLimiteEstoqueRuim(), getLimiteEstoqueBaixo(), getLimiteEstoqueBom());
    }

    public String getBadgeStyleClass(Produto produto) {
        int qtd = produto != null && produto.getQuantidade() != null ? produto.getQuantidade() : 0;
        return getBadgeStyleClass(qtd, produto);
    }

    public String getBadgeStyleClass(int quantidade, Produto produto) {
        return getBadgeStyleClassParaLimites(quantidade,
                getLimiteRuimEfetivo(produto),
                getLimiteBaixoEfetivo(produto),
                getLimiteBomEfetivo(produto));
    }

    public String getBadgeStyleClass(ProdutoCor cor, Produto produto) {
        int qtd = cor != null && cor.getQuantidade() != null ? cor.getQuantidade() : 0;
        return getBadgeStyleClassParaLimites(qtd,
                getLimiteRuimEfetivo(cor, produto),
                getLimiteBaixoEfetivo(cor, produto),
                getLimiteBomEfetivo(cor, produto));
    }

    public static String getBadgeStyleClassParaLimite(int quantidade, int limiteBaixo) {
        int b = sanitizarLimite(limiteBaixo);
        return getBadgeStyleClassParaLimites(quantidade, DEFAULT_LIMITE_ESTOQUE_RUIM, b, b + 1);
    }

    public static String getBadgeStyleClassParaLimites(int quantidade, int limiteRuim, int limiteBaixo) {
        int r = sanitizarLimite(limiteRuim);
        int b = Math.max(r, sanitizarLimite(limiteBaixo));
        return getBadgeStyleClassParaLimites(quantidade, r, b, b + 1);
    }

    public static String getBadgeStyleClassParaLimites(int quantidade, int limiteRuim, int limiteBaixo, int limiteBom) {
        return switch (getNivelEstoqueParaLimites(quantidade, limiteRuim, limiteBaixo, limiteBom)) {
            case RUIM -> "badge-stock-empty";
            case BAIXO -> "badge-stock-low";
            case BOM -> "badge-stock-ok";
        };
    }

    public String getCorTextoEstoque(int quantidade) {
        return getCorTextoEstoqueParaLimites(quantidade, getLimiteEstoqueRuim(), getLimiteEstoqueBaixo(), getLimiteEstoqueBom());
    }

    public String getCorTextoEstoque(Produto produto) {
        int qtd = produto != null && produto.getQuantidade() != null ? produto.getQuantidade() : 0;
        return getCorTextoEstoque(qtd, produto);
    }

    public String getCorTextoEstoque(int quantidade, Produto produto) {
        return getCorTextoEstoqueParaLimites(quantidade,
                getLimiteRuimEfetivo(produto),
                getLimiteBaixoEfetivo(produto),
                getLimiteBomEfetivo(produto));
    }

    public String getCorTextoEstoque(ProdutoCor cor, Produto produto) {
        int qtd = cor != null && cor.getQuantidade() != null ? cor.getQuantidade() : 0;
        return getCorTextoEstoqueParaLimites(qtd,
                getLimiteRuimEfetivo(cor, produto),
                getLimiteBaixoEfetivo(cor, produto),
                getLimiteBomEfetivo(cor, produto));
    }

    public static String getCorTextoEstoqueParaLimites(int quantidade, int limiteRuim, int limiteBaixo) {
        int r = sanitizarLimite(limiteRuim);
        int b = Math.max(r, sanitizarLimite(limiteBaixo));
        return getCorTextoEstoqueParaLimites(quantidade, r, b, b + 1);
    }

    public static String getCorTextoEstoqueParaLimites(int quantidade, int limiteRuim, int limiteBaixo, int limiteBom) {
        return switch (getNivelEstoqueParaLimites(quantidade, limiteRuim, limiteBaixo, limiteBom)) {
            case RUIM -> "#DC2626";
            case BAIXO -> "#C2410C";
            case BOM -> "#16A34A";
        };
    }

    public String getStatusTexto(int quantidade) {
        return getStatusTextoParaLimites(quantidade, getLimiteEstoqueRuim(), getLimiteEstoqueBaixo(), getLimiteEstoqueBom());
    }

    public String getStatusTexto(Produto produto) {
        int qtd = produto != null && produto.getQuantidade() != null ? produto.getQuantidade() : 0;
        return getStatusTexto(qtd, produto);
    }

    public String getStatusTexto(int quantidade, Produto produto) {
        return getStatusTextoParaLimites(quantidade,
                getLimiteRuimEfetivo(produto),
                getLimiteBaixoEfetivo(produto),
                getLimiteBomEfetivo(produto));
    }

    public String getStatusTexto(ProdutoCor cor, Produto produto) {
        int qtd = cor != null && cor.getQuantidade() != null ? cor.getQuantidade() : 0;
        return getStatusTextoParaLimites(qtd,
                getLimiteRuimEfetivo(cor, produto),
                getLimiteBaixoEfetivo(cor, produto),
                getLimiteBomEfetivo(cor, produto));
    }

    public static String getStatusTextoParaLimites(int quantidade, int limiteRuim, int limiteBaixo) {
        int r = sanitizarLimite(limiteRuim);
        int b = Math.max(r, sanitizarLimite(limiteBaixo));
        return getStatusTextoParaLimites(quantidade, r, b, b + 1);
    }

    public static String getStatusTextoParaLimites(int quantidade, int limiteRuim, int limiteBaixo, int limiteBom) {
        if (quantidade <= 0) {
            return "SEM ESTOQUE";
        }
        return switch (getNivelEstoqueParaLimites(quantidade, limiteRuim, limiteBaixo, limiteBom)) {
            case RUIM -> "ESTOQUE RUIM";
            case BAIXO -> "POUCO ESTOQUE";
            case BOM -> "EM ESTOQUE";
        };
    }

    public boolean isEstoqueDisponivelRegular(int quantidade) {
        return getNivelEstoqueParaLimites(quantidade, getLimiteEstoqueRuim(), getLimiteEstoqueBaixo(), getLimiteEstoqueBom())
                == NivelEstoque.BOM;
    }

    public boolean isEstoqueBaixo(int quantidade) {
        return getNivelEstoqueParaLimites(quantidade, getLimiteEstoqueRuim(), getLimiteEstoqueBaixo(), getLimiteEstoqueBom())
                == NivelEstoque.BAIXO;
    }

    public boolean isEstoqueRuim(int quantidade) {
        return getNivelEstoqueParaLimites(quantidade, getLimiteEstoqueRuim(), getLimiteEstoqueBaixo(), getLimiteEstoqueBom())
                == NivelEstoque.RUIM;
    }

    public boolean isEstoqueBom(Produto produto) {
        int qtd = produto != null && produto.getQuantidade() != null ? produto.getQuantidade() : 0;
        return getNivelEstoqueParaLimites(qtd, getLimiteRuimEfetivo(produto), getLimiteBaixoEfetivo(produto), getLimiteBomEfetivo(produto))
                == NivelEstoque.BOM;
    }

    public boolean isEstoqueBaixo(Produto produto) {
        int qtd = produto != null && produto.getQuantidade() != null ? produto.getQuantidade() : 0;
        return getNivelEstoqueParaLimites(qtd, getLimiteRuimEfetivo(produto), getLimiteBaixoEfetivo(produto), getLimiteBomEfetivo(produto))
                == NivelEstoque.BAIXO;
    }

    public boolean isEstoqueRuim(Produto produto) {
        int qtd = produto != null && produto.getQuantidade() != null ? produto.getQuantidade() : 0;
        return getNivelEstoqueParaLimites(qtd, getLimiteRuimEfetivo(produto), getLimiteBaixoEfetivo(produto), getLimiteBomEfetivo(produto))
                == NivelEstoque.RUIM;
    }

    public static String formatarResumoLimites(int limiteRuim, int limiteBaixo) {
        int r = sanitizarLimite(limiteRuim);
        int b = Math.max(r, sanitizarLimite(limiteBaixo));
        return formatarResumoLimites(r, b, b + 1);
    }

    public static String formatarResumoLimites(int limiteRuim, int limiteBaixo, int limiteBom) {
        int r = sanitizarLimite(limiteRuim);
        int b = Math.max(r, sanitizarLimite(limiteBaixo));
        int g = Math.max(b + 1, sanitizarLimite(limiteBom));
        String faixaRuim = r == 0 ? "0 un." : ("0 a " + r + " un.");
        int fimLaranja = g - 1;
        String faixaBaixo;
        if (fimLaranja > r) {
            int inicio = r + 1;
            faixaBaixo = (inicio == fimLaranja) ? (fimLaranja + " un.") : (inicio + " a " + fimLaranja + " un.");
        } else {
            faixaBaixo = "desativado";
        }
        return "Bom (Verde): ≥ " + g + " un. | Baixo (Laranja): " + faixaBaixo + " | Ruim (Vermelho): " + faixaRuim;
    }

    private void notificarPropertiesNaFxThread(int ruim, int baixo, int bom) {
        Runnable update = () -> {
            limiteRuimProperty.set(ruim);
            limiteProperty.set(baixo);
            limiteBomProperty.set(bom);
            versaoLimitesProperty.set(versaoLimitesProperty.get() + 1);
        };
        try {
            if (Platform.isFxApplicationThread()) {
                update.run();
            } else {
                Platform.runLater(update);
            }
        } catch (IllegalStateException ignored) {
            update.run();
        }
    }

    private void incrementarVersaoNaFxThread() {
        Runnable update = () -> versaoLimitesProperty.set(versaoLimitesProperty.get() + 1);
        try {
            if (Platform.isFxApplicationThread()) {
                update.run();
            } else {
                Platform.runLater(update);
            }
        } catch (IllegalStateException ignored) {
            update.run();
        }
    }

    // --- Modal Global de Padrão de Cores (3 campos 100% independentes + confirmação de escopo) ---

    public void abrirModalConfiguracao(Window owner, Runnable onSalvoCallback) {
        abrirModalConfiguracao(owner, null, onSalvoCallback);
    }

    public void abrirModalConfiguracao(Window owner, ProdutoDAO produtoDAO, Runnable onSalvoCallback) {
        int ruimAtual = getLimiteEstoqueRuim();
        int baixoAtual = Math.max(ruimAtual, getLimiteEstoqueBaixo());
        int bomAtual = Math.max(baixoAtual + 1, getLimiteEstoqueBom());

        Stage stage = new Stage();
        MainApp.applyAppIcon(stage);
        stage.setTitle("SWStock - Configurar Padrão de Cores de Estoque");
        stage.initModality(Modality.WINDOW_MODAL);
        if (owner != null) {
            stage.initOwner(owner);
        }
        stage.setResizable(false);

        VBox root = new VBox(0);
        root.getStyleClass().add("base-modal-root");
        root.setPrefWidth(580);

        // Cabeçalho executivo
        HBox header = new HBox(14);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("base-modal-header");

        StackPane iconBadge = new StackPane();
        iconBadge.getStyleClass().add("switch-operator-icon-badge");
        SVGPath svgIcon = new SVGPath();
        svgIcon.setContent("M12 3c-4.97 0-9 4.03-9 9s4.03 9 9 9c.83 0 1.5-.67 1.5-1.5 0-.39-.15-.74-.39-1.01-.23-.26-.38-.61-.38-.99 0-.83.67-1.5 1.5-1.5H16c2.76 0 5-2.24 5-5 0-4.42-4.03-8-9-8zm-5.5 9c-.83 0-1.5-.67-1.5-1.5S5.67 9 6.5 9 8 9.67 8 10.5 7.33 12 6.5 12zm3-4C8.67 8 8 7.33 8 6.5S8.67 5 9.5 5s1.5.67 1.5 1.5S10.33 8 9.5 8zm5 0c-.83 0-1.5-.67-1.5-1.5S13.67 5 14.5 5s1.5.67 1.5 1.5S15.33 8 14.5 8zm3 4c-.83 0-1.5-.67-1.5-1.5S16.67 9 17.5 9s1.5.67 1.5 1.5-.67 1.5-1.5 1.5z");
        svgIcon.setFill(Color.WHITE);
        svgIcon.setScaleX(0.88);
        svgIcon.setScaleY(0.88);
        iconBadge.getChildren().add(new Group(svgIcon));

        VBox headerText = new VBox(3);
        headerText.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(headerText, Priority.ALWAYS);
        Label lblTitulo = new Label("Padrão de Cores do Estoque");
        lblTitulo.getStyleClass().add("switch-operator-title");
        Label lblSub = new Label("Defina separadamente os limites padrão para Bom (Verde), Baixo (Laranja) e Ruim (Vermelho). Cada produto e cada cor também podem ter seus próprios limites.");
        lblSub.getStyleClass().add("switch-operator-subtitle");
        lblSub.setWrapText(true);
        headerText.getChildren().addAll(lblTitulo, lblSub);
        header.getChildren().addAll(iconBadge, headerText);

        VBox body = new VBox(14);
        body.setPadding(new Insets(20, 24, 20, 24));

        VBox inputCard = new VBox(12);
        inputCard.getStyleClass().add("base-stock-card");

        Label lblCampo = new Label("LIMITES PADRÃO DE QUANTIDADE (EDITÁVEIS SEPARADAMENTE):");
        lblCampo.getStyleClass().add("login-field-label");

        TextField txtBom = criarCampoNumerico(bomAtual);
        TextField txtBaixo = criarCampoNumerico(baixoAtual);
        TextField txtRuim = criarCampoNumerico(ruimAtual);

        Button btnBomMenos = criarBotaoStepper("−", "stepper-btn-minus");
        Button btnBomMais = criarBotaoStepper("+", "stepper-btn-plus");
        Button btnBaixoMenos = criarBotaoStepper("−", "stepper-btn-minus");
        Button btnBaixoMais = criarBotaoStepper("+", "stepper-btn-plus");
        Button btnRuimMenos = criarBotaoStepper("−", "stepper-btn-minus");
        Button btnRuimMais = criarBotaoStepper("+", "stepper-btn-plus");

        HBox rowInputBom = criarLinhaControleNivel("Bom (Verde)", "a partir de", "un. ou mais", "#15803D", "#DCFCE7",
                btnBomMenos, txtBom, btnBomMais);
        HBox rowInputBaixo = criarLinhaControleNivel("Baixo (Laranja)", "até", "un.", "#C2410C", "#FFEDD5",
                btnBaixoMenos, txtBaixo, btnBaixoMais);
        HBox rowInputRuim = criarLinhaControleNivel("Ruim (Vermelho)", "até", "un.", "#B91C1C", "#FEE2E2",
                btnRuimMenos, txtRuim, btnRuimMais);

        Label lblValidacao = new Label();
        lblValidacao.setStyle("-fx-text-fill: #DC2626; -fx-font-size: 11.5px; -fx-font-weight: bold;");
        lblValidacao.setWrapText(true);
        lblValidacao.setVisible(false);
        lblValidacao.setManaged(false);

        inputCard.getChildren().addAll(lblCampo, rowInputBom, rowInputBaixo, rowInputRuim, lblValidacao);

        // Pré-visualização ao vivo das 3 faixas de cor
        VBox previewBox = new VBox(8);
        previewBox.setStyle("-fx-background-color: #FFFFFF; -fx-border-color: #E2E8F0; -fx-border-radius: 10px; -fx-background-radius: 10px; -fx-padding: 13px 16px;");

        Label lblPreviewTitle = new Label("PRÉVIA DAS FAIXAS DE COR");
        lblPreviewTitle.getStyleClass().add("login-field-label");

        Label lblDescVerde = new Label();
        lblDescVerde.setStyle("-fx-font-size: 12.5px; -fx-text-fill: #1E293B; -fx-font-weight: bold;");
        Label badgeVerde = new Label();
        badgeVerde.getStyleClass().add("badge-stock-ok");
        Region sp1 = new Region();
        HBox.setHgrow(sp1, Priority.ALWAYS);
        HBox rowVerde = new HBox(10, lblDescVerde, sp1, badgeVerde);
        rowVerde.setAlignment(Pos.CENTER_LEFT);

        Label lblDescLaranja = new Label();
        lblDescLaranja.setStyle("-fx-font-size: 12.5px; -fx-text-fill: #1E293B; -fx-font-weight: bold;");
        Label badgeLaranja = new Label();
        badgeLaranja.getStyleClass().add("badge-stock-low");
        Region sp2 = new Region();
        HBox.setHgrow(sp2, Priority.ALWAYS);
        HBox rowLaranja = new HBox(10, lblDescLaranja, sp2, badgeLaranja);
        rowLaranja.setAlignment(Pos.CENTER_LEFT);

        Label lblDescVermelho = new Label();
        lblDescVermelho.setStyle("-fx-font-size: 12.5px; -fx-text-fill: #1E293B; -fx-font-weight: bold;");
        Label badgeVermelho = new Label();
        badgeVermelho.getStyleClass().add("badge-stock-empty");
        Region sp3 = new Region();
        HBox.setHgrow(sp3, Priority.ALWAYS);
        HBox rowVermelho = new HBox(10, lblDescVermelho, sp3, badgeVermelho);
        rowVermelho.setAlignment(Pos.CENTER_LEFT);

        previewBox.getChildren().addAll(lblPreviewTitle, rowVerde, rowLaranja, rowVermelho);

        Button btnSalvar = new Button("Salvar Padrão");
        btnSalvar.getStyleClass().add("switch-btn-confirm");
        btnSalvar.setDefaultButton(true);

        Runnable atualizarPreview = () -> {
            String sRuim = txtRuim.getText();
            String sBaixo = txtBaixo.getText();
            String sBom = txtBom.getText();
            if (sRuim == null || sRuim.trim().isEmpty()
                    || sBaixo == null || sBaixo.trim().isEmpty()
                    || sBom == null || sBom.trim().isEmpty()) {
                lblValidacao.setText("Preencha os três campos (Bom, Baixo e Ruim).");
                lblValidacao.setVisible(true);
                lblValidacao.setManaged(true);
                btnSalvar.setDisable(true);
                return;
            }
            int r = parseTextoLimite(sRuim);
            int b = parseTextoLimite(sBaixo);
            int g = parseTextoLimite(sBom);

            if (b < r) {
                lblValidacao.setText("O nível Baixo (Laranja: " + b + ") deve ser maior ou igual ao Ruim (Vermelho: " + r + ").");
                lblValidacao.setVisible(true);
                lblValidacao.setManaged(true);
                btnSalvar.setDisable(true);
                return;
            }
            if (g <= b) {
                lblValidacao.setText("O nível Bom (Verde: " + g + ") deve ser maior que o nível Baixo (Laranja: " + b + ").");
                lblValidacao.setVisible(true);
                lblValidacao.setManaged(true);
                btnSalvar.setDisable(true);
                return;
            }

            lblValidacao.setVisible(false);
            lblValidacao.setManaged(false);
            btnSalvar.setDisable(false);

            lblDescVerde.setText("Verde (Estoque Bom): " + g + " un. ou mais");
            badgeVerde.setText("≥ " + g + " un.");

            int fimLaranja = g - 1;
            if (fimLaranja > r) {
                int inicioLaranja = r + 1;
                if (b == fimLaranja) {
                    lblDescLaranja.setText(inicioLaranja == fimLaranja
                            ? "Laranja (Estoque Baixo): " + fimLaranja + " un."
                            : "Laranja (Estoque Baixo): de " + inicioLaranja + " até " + fimLaranja + " un.");
                } else {
                    lblDescLaranja.setText("Laranja (Baixo): até " + b + " un. (e " + (b + 1) + "–" + fimLaranja + " un. até atingir Bom)");
                }
                badgeLaranja.setText(inicioLaranja == fimLaranja ? (fimLaranja + " un.") : (inicioLaranja + "–" + fimLaranja + " un."));
                rowLaranja.setOpacity(1.0);
            } else {
                lblDescLaranja.setText("Laranja (Estoque Baixo): desativado");
                badgeLaranja.setText("—");
                rowLaranja.setOpacity(0.55);
            }

            if (r == 0) {
                lblDescVermelho.setText("Vermelho (Estoque Ruim / Zerado): 0 un.");
                badgeVermelho.setText("0 un.");
            } else {
                lblDescVermelho.setText("Vermelho (Estoque Ruim): de 0 até " + r + " un.");
                badgeVermelho.setText("0–" + r + " un.");
            }
        };

        // Cada campo é 100% independente — editar um NUNCA sobrescreve os outros dois!
        txtBom.textProperty().addListener((obs, o, n) -> atualizarPreview.run());
        txtBaixo.textProperty().addListener((obs, o, n) -> atualizarPreview.run());
        txtRuim.textProperty().addListener((obs, o, n) -> atualizarPreview.run());

        btnBomMenos.setOnAction(e -> {
            int val = parseTextoLimite(txtBom.getText());
            if (val > 1) txtBom.setText(String.valueOf(val - 1));
        });
        btnBomMais.setOnAction(e -> txtBom.setText(String.valueOf(sanitizarLimite(parseTextoLimite(txtBom.getText()) + 1))));

        btnBaixoMenos.setOnAction(e -> {
            int val = parseTextoLimite(txtBaixo.getText());
            if (val > 0) txtBaixo.setText(String.valueOf(val - 1));
        });
        btnBaixoMais.setOnAction(e -> txtBaixo.setText(String.valueOf(sanitizarLimite(parseTextoLimite(txtBaixo.getText()) + 1))));

        btnRuimMenos.setOnAction(e -> {
            int val = parseTextoLimite(txtRuim.getText());
            if (val > 0) txtRuim.setText(String.valueOf(val - 1));
        });
        btnRuimMais.setOnAction(e -> txtRuim.setText(String.valueOf(sanitizarLimite(parseTextoLimite(txtRuim.getText()) + 1))));

        atualizarPreview.run();

        // Rodapé
        HBox footer = new HBox(10);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.getStyleClass().add("base-modal-footer");

        Button btnPadrao = new Button("Restaurar Padrão (0 / 5 / 6)");
        btnPadrao.getStyleClass().add("btn-mini-slate");
        btnPadrao.setOnAction(e -> {
            txtRuim.setText(String.valueOf(DEFAULT_LIMITE_ESTOQUE_RUIM));
            txtBaixo.setText(String.valueOf(DEFAULT_LIMITE_ESTOQUE_BAIXO));
            txtBom.setText(String.valueOf(DEFAULT_LIMITE_ESTOQUE_BOM));
        });

        Region spacerFooter = new Region();
        HBox.setHgrow(spacerFooter, Priority.ALWAYS);

        Button btnCancelar = new Button("Cancelar");
        btnCancelar.getStyleClass().add("switch-btn-cancel");
        btnCancelar.setOnAction(e -> stage.close());

        SVGPath checkIcon = new SVGPath();
        checkIcon.setContent("M9 16.17L4.83 12l-1.42 1.41L9 19 21 7l-1.41-1.41z");
        checkIcon.setFill(Color.WHITE);
        checkIcon.setScaleX(0.72);
        checkIcon.setScaleY(0.72);
        btnSalvar.setGraphic(new Group(checkIcon));
        btnSalvar.setGraphicTextGap(8);

        btnSalvar.setOnAction(e -> {
            int novoRuim = parseTextoLimite(txtRuim.getText());
            int novoBaixo = parseTextoLimite(txtBaixo.getText());
            int novoBom = parseTextoLimite(txtBom.getText());
            if (novoBaixo < novoRuim || novoBom <= novoBaixo) {
                atualizarPreview.run();
                return;
            }

            int qtdProdCustom = 0;
            int qtdCorCustom = 0;
            ProdutoDAO pDao = produtoDAO != null ? produtoDAO : new ProdutoDAO();
            ProdutoCorDAO cDao = new ProdutoCorDAO(pDao.getDatabaseManager());
            try {
                qtdProdCustom = pDao.countProdutosComLimitePersonalizado();
                qtdCorCustom = cDao.countCoresComLimitePersonalizado();
            } catch (Exception ex) {
                LOGGER.log(Level.WARNING, "Não foi possível contar itens com limites personalizados.", ex);
            }

            Optional<EscopoAplicacaoPadrao> escolha = exibirConfirmacaoAplicacaoPadrao(
                    stage, novoRuim, novoBaixo, novoBom, qtdProdCustom, qtdCorCustom);
            if (escolha.isEmpty()) {
                return;
            }

            boolean aplicarTodos = escolha.get() == EscopoAplicacaoPadrao.TODOS_PRODUTOS;
            try {
                aplicarPadraoProdutos(novoRuim, novoBaixo, novoBom, aplicarTodos, pDao, cDao);
                stage.close();
                if (onSalvoCallback != null) {
                    onSalvoCallback.run();
                }
            } catch (SQLException ex) {
                LOGGER.log(Level.SEVERE, "Erro ao aplicar padrão de cores de estoque nos produtos.", ex);
                lblValidacao.setText("Erro ao salvar no banco de dados: " + ex.getMessage());
                lblValidacao.setVisible(true);
                lblValidacao.setManaged(true);
            }
        });

        footer.getChildren().addAll(btnPadrao, spacerFooter, btnCancelar, btnSalvar);

        body.getChildren().addAll(inputCard, previewBox, footer);
        root.getChildren().addAll(header, body);

        Scene scene = new Scene(root);
        var cssUrl = StockThresholdManager.class.getResource("/com/swstock/css/styles.css");
        if (cssUrl != null) {
            scene.getStylesheets().add(cssUrl.toExternalForm());
        }
        stage.setScene(scene);
        stage.sizeToScene();
        stage.centerOnScreen();

        stage.addEventHandler(WindowEvent.WINDOW_SHOWN, ev -> Platform.runLater(() -> {
            txtBom.requestFocus();
            txtBom.selectAll();
        }));

        stage.showAndWait();
    }

    /**
     * Modal dedicado para definir os limites individuais (Verde / Laranja / Vermelho) de uma cor específica
     * diretamente pela janela "Ver Cores".
     */
    public void abrirModalLimitesCor(Window owner, Produto produto, ProdutoCor cor,
                                     ProdutoCorDAO produtoCorDAO, Runnable onSalvoCallback) {
        if (cor == null || cor.getId() == null) return;

        int rInicial = getLimiteRuimEfetivo(cor, produto);
        int bInicial = getLimiteBaixoEfetivo(cor, produto);
        int gInicial = getLimiteBomEfetivo(cor, produto);
        boolean personalizadoInicial = cor.hasLimiteEstoquePersonalizado();

        Stage stage = new Stage();
        MainApp.applyAppIcon(stage);
        stage.setTitle("SWStock - Limites de Estoque da Cor: " + formatarRotuloCor(cor));
        stage.initModality(Modality.WINDOW_MODAL);
        if (owner != null) {
            stage.initOwner(owner);
        }
        stage.setResizable(false);

        VBox root = new VBox(0);
        root.getStyleClass().add("base-modal-root");
        root.setPrefWidth(560);

        HBox header = new HBox(14);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("base-modal-header");

        StackPane iconBadge = new StackPane();
        iconBadge.getStyleClass().add("switch-operator-icon-badge");
        SVGPath svgIcon = new SVGPath();
        svgIcon.setContent("M12 3c-4.97 0-9 4.03-9 9s4.03 9 9 9c.83 0 1.5-.67 1.5-1.5 0-.39-.15-.74-.39-1.01-.23-.26-.38-.61-.38-.99 0-.83.67-1.5 1.5-1.5H16c2.76 0 5-2.24 5-5 0-4.42-4.03-8-9-8z");
        svgIcon.setFill(Color.WHITE);
        svgIcon.setScaleX(0.88);
        svgIcon.setScaleY(0.88);
        iconBadge.getChildren().add(new Group(svgIcon));

        VBox headerText = new VBox(3);
        headerText.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(headerText, Priority.ALWAYS);
        Label lblTitulo = new Label("Limites da Cor: " + formatarRotuloCor(cor));
        lblTitulo.getStyleClass().add("switch-operator-title");
        String prodNome = produto != null && produto.getNome() != null ? produto.getNome() : "Produto";
        Label lblSub = new Label(prodNome + " • Estoque atual desta cor: " + cor.getQuantidade() + " un.");
        lblSub.getStyleClass().add("switch-operator-subtitle");
        lblSub.setWrapText(true);
        headerText.getChildren().addAll(lblTitulo, lblSub);
        header.getChildren().addAll(iconBadge, headerText);

        VBox body = new VBox(14);
        body.setPadding(new Insets(20, 24, 20, 24));

        CheckBox chkProprio = new CheckBox("Definir limites próprios para esta cor (sobrescreve o limite do produto/padrão)");
        chkProprio.setSelected(personalizadoInicial);
        chkProprio.setStyle("-fx-font-size: 12px; -fx-font-weight: bold; -fx-text-fill: #1E293B; -fx-cursor: hand;");

        VBox inputCard = new VBox(12);
        inputCard.getStyleClass().add("base-stock-card");

        TextField txtBom = criarCampoNumerico(gInicial);
        TextField txtBaixo = criarCampoNumerico(bInicial);
        TextField txtRuim = criarCampoNumerico(rInicial);

        Button btnBomMenos = criarBotaoStepper("−", "stepper-btn-minus");
        Button btnBomMais = criarBotaoStepper("+", "stepper-btn-plus");
        Button btnBaixoMenos = criarBotaoStepper("−", "stepper-btn-minus");
        Button btnBaixoMais = criarBotaoStepper("+", "stepper-btn-plus");
        Button btnRuimMenos = criarBotaoStepper("−", "stepper-btn-minus");
        Button btnRuimMais = criarBotaoStepper("+", "stepper-btn-plus");

        HBox rowBom = criarLinhaControleNivel("Bom (Verde)", "a partir de", "un. ou mais", "#15803D", "#DCFCE7",
                btnBomMenos, txtBom, btnBomMais);
        HBox rowBaixo = criarLinhaControleNivel("Baixo (Laranja)", "até", "un.", "#C2410C", "#FFEDD5",
                btnBaixoMenos, txtBaixo, btnBaixoMais);
        HBox rowRuim = criarLinhaControleNivel("Ruim (Vermelho)", "até", "un.", "#B91C1C", "#FEE2E2",
                btnRuimMenos, txtRuim, btnRuimMais);

        Label lblValidacao = new Label();
        lblValidacao.setStyle("-fx-text-fill: #DC2626; -fx-font-size: 11.5px; -fx-font-weight: bold;");
        lblValidacao.setWrapText(true);
        lblValidacao.setVisible(false);
        lblValidacao.setManaged(false);

        inputCard.getChildren().addAll(chkProprio, rowBom, rowBaixo, rowRuim, lblValidacao);

        Button btnSalvar = new Button("Salvar Limites da Cor");
        btnSalvar.getStyleClass().add("switch-btn-confirm");
        btnSalvar.setDefaultButton(true);

        AtomicBoolean updating = new AtomicBoolean(false);

        Runnable validar = () -> {
            if (!chkProprio.isSelected()) {
                lblValidacao.setVisible(false);
                lblValidacao.setManaged(false);
                btnSalvar.setDisable(false);
                return;
            }
            if (txtRuim.getText().trim().isEmpty() || txtBaixo.getText().trim().isEmpty() || txtBom.getText().trim().isEmpty()) {
                lblValidacao.setText("Preencha os três campos (Bom, Baixo e Ruim).");
                lblValidacao.setVisible(true);
                lblValidacao.setManaged(true);
                btnSalvar.setDisable(true);
                return;
            }
            int r = parseTextoLimite(txtRuim.getText());
            int b = parseTextoLimite(txtBaixo.getText());
            int g = parseTextoLimite(txtBom.getText());
            if (b < r) {
                lblValidacao.setText("O nível Baixo (Laranja) deve ser maior ou igual ao Ruim (Vermelho).");
                lblValidacao.setVisible(true);
                lblValidacao.setManaged(true);
                btnSalvar.setDisable(true);
            } else if (g <= b) {
                lblValidacao.setText("O nível Bom (Verde) deve ser maior que o nível Baixo (Laranja).");
                lblValidacao.setVisible(true);
                lblValidacao.setManaged(true);
                btnSalvar.setDisable(true);
            } else {
                lblValidacao.setVisible(false);
                lblValidacao.setManaged(false);
                btnSalvar.setDisable(false);
            }
        };

        Runnable ativarEValidar = () -> {
            if (!updating.get()) {
                updating.set(true);
                try {
                    chkProprio.setSelected(true);
                } finally {
                    updating.set(false);
                }
            }
            validar.run();
        };

        txtBom.textProperty().addListener((obs, o, n) -> ativarEValidar.run());
        txtBaixo.textProperty().addListener((obs, o, n) -> ativarEValidar.run());
        txtRuim.textProperty().addListener((obs, o, n) -> ativarEValidar.run());

        chkProprio.selectedProperty().addListener((obs, o, n) -> {
            if (updating.get()) return;
            if (!Boolean.TRUE.equals(n)) {
                updating.set(true);
                try {
                    txtRuim.setText(String.valueOf(getLimiteRuimEfetivo(produto)));
                    txtBaixo.setText(String.valueOf(getLimiteBaixoEfetivo(produto)));
                    txtBom.setText(String.valueOf(getLimiteBomEfetivo(produto)));
                } finally {
                    updating.set(false);
                }
            }
            validar.run();
        });

        btnBomMenos.setOnAction(e -> {
            int val = parseTextoLimite(txtBom.getText());
            if (val > 1) txtBom.setText(String.valueOf(val - 1));
        });
        btnBomMais.setOnAction(e -> txtBom.setText(String.valueOf(sanitizarLimite(parseTextoLimite(txtBom.getText()) + 1))));

        btnBaixoMenos.setOnAction(e -> {
            int val = parseTextoLimite(txtBaixo.getText());
            if (val > 0) txtBaixo.setText(String.valueOf(val - 1));
        });
        btnBaixoMais.setOnAction(e -> txtBaixo.setText(String.valueOf(sanitizarLimite(parseTextoLimite(txtBaixo.getText()) + 1))));

        btnRuimMenos.setOnAction(e -> {
            int val = parseTextoLimite(txtRuim.getText());
            if (val > 0) txtRuim.setText(String.valueOf(val - 1));
        });
        btnRuimMais.setOnAction(e -> txtRuim.setText(String.valueOf(sanitizarLimite(parseTextoLimite(txtRuim.getText()) + 1))));

        Button btnVoltarPadrao = new Button("Herdar do Produto");
        btnVoltarPadrao.getStyleClass().add("btn-mini-slate");
        btnVoltarPadrao.setOnAction(e -> chkProprio.setSelected(false));

        Button btnCancelar = new Button("Cancelar");
        btnCancelar.getStyleClass().add("switch-btn-cancel");
        btnCancelar.setOnAction(e -> stage.close());

        btnSalvar.setOnAction(e -> {
            Integer limBom = null;
            Integer limBaixo = null;
            Integer limRuim = null;
            if (chkProprio.isSelected()) {
                int r = parseTextoLimite(txtRuim.getText());
                int b = parseTextoLimite(txtBaixo.getText());
                int g = parseTextoLimite(txtBom.getText());
                if (b < r || g <= b) {
                    validar.run();
                    return;
                }
                limRuim = r;
                limBaixo = b;
                limBom = g;
            }
            try {
                ProdutoCorDAO dao = produtoCorDAO != null ? produtoCorDAO : new ProdutoCorDAO();
                dao.updateLimitesEstoque(cor.getId(), limBom, limBaixo, limRuim);
                cor.setLimiteEstoqueBom(limBom);
                cor.setLimiteEstoqueBaixo(limBaixo);
                cor.setLimiteEstoqueRuim(limRuim);
                incrementarVersaoNaFxThread();
                stage.close();
                if (onSalvoCallback != null) {
                    onSalvoCallback.run();
                }
            } catch (SQLException ex) {
                LOGGER.log(Level.SEVERE, "Erro ao salvar limites individuais da cor.", ex);
                lblValidacao.setText("Erro ao salvar no banco: " + ex.getMessage());
                lblValidacao.setVisible(true);
                lblValidacao.setManaged(true);
            }
        });

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox footer = new HBox(10, btnVoltarPadrao, spacer, btnCancelar, btnSalvar);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.getStyleClass().add("base-modal-footer");

        body.getChildren().addAll(inputCard, footer);
        root.getChildren().addAll(header, body);

        Scene scene = new Scene(root);
        var cssUrl = StockThresholdManager.class.getResource("/com/swstock/css/styles.css");
        if (cssUrl != null) {
            scene.getStylesheets().add(cssUrl.toExternalForm());
        }
        stage.setScene(scene);
        stage.sizeToScene();
        stage.centerOnScreen();
        stage.showAndWait();
    }

    /**
     * Exibe a janela de confirmação perguntando se o padrão deve ser aplicado apenas aos itens
     * que ainda não possuem valores individuais setados ou para todos os produtos.
     */
    private Optional<EscopoAplicacaoPadrao> exibirConfirmacaoAplicacaoPadrao(Window owner, int limiteRuim, int limiteBaixo,
                                                                             int limiteBom, int qtdProdCustom, int qtdCorCustom) {
        Stage confirmStage = new Stage();
        MainApp.applyAppIcon(confirmStage);
        confirmStage.setTitle("SWStock - Confirmar Aplicação do Padrão");
        confirmStage.initModality(Modality.WINDOW_MODAL);
        if (owner != null) {
            confirmStage.initOwner(owner);
        }
        confirmStage.setResizable(false);

        AtomicReference<EscopoAplicacaoPadrao> resultado = new AtomicReference<>(null);

        VBox root = new VBox(0);
        root.getStyleClass().add("base-modal-root");
        root.setPrefWidth(540);

        HBox header = new HBox(14);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("base-modal-header");

        StackPane iconBadge = new StackPane();
        iconBadge.getStyleClass().add("switch-operator-icon-badge");
        SVGPath svgIcon = new SVGPath();
        svgIcon.setContent("M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm1 15h-2v-2h2v2zm0-4h-2V7h2v6z");
        svgIcon.setFill(Color.WHITE);
        svgIcon.setScaleX(0.88);
        svgIcon.setScaleY(0.88);
        iconBadge.getChildren().add(new Group(svgIcon));

        VBox headerText = new VBox(3);
        headerText.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(headerText, Priority.ALWAYS);
        Label lblTitulo = new Label("Confirmar Alteração para Padrão");
        lblTitulo.getStyleClass().add("switch-operator-title");
        Label lblSub = new Label("Escolha como o novo padrão será aplicado aos produtos e cores cadastrados.");
        lblSub.getStyleClass().add("switch-operator-subtitle");
        lblSub.setWrapText(true);
        headerText.getChildren().addAll(lblTitulo, lblSub);
        header.getChildren().addAll(iconBadge, headerText);

        VBox body = new VBox(14);
        body.setPadding(new Insets(20, 24, 20, 24));

        VBox msgCard = new VBox(8);
        msgCard.setStyle("-fx-background-color: #FFFFFF; -fx-border-color: #E2E8F0; -fx-border-radius: 10px; -fx-background-radius: 10px; -fx-padding: 16px;");

        Label lblPergunta = new Label("Deseja alterar para padrão os que não possuem valores setados ou para todos os produtos?");
        lblPergunta.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: #0F172A;");
        lblPergunta.setWrapText(true);

        Label lblResumo = new Label("Novo padrão: " + formatarResumoLimites(limiteRuim, limiteBaixo, limiteBom));
        lblResumo.setStyle("-fx-font-size: 12px; -fx-text-fill: #334155; -fx-font-weight: bold;");
        lblResumo.setWrapText(true);

        String infoPersonalizados;
        if (qtdProdCustom == 0 && qtdCorCustom == 0) {
            infoPersonalizados = "Nenhum produto ou cor possui limite individual definido no momento.";
        } else {
            infoPersonalizados = "Atualmente há " + qtdProdCustom + (qtdProdCustom == 1 ? " produto" : " produtos")
                    + " e " + qtdCorCustom + (qtdCorCustom == 1 ? " cor" : " cores")
                    + " com limites individuais definidos.";
        }
        Label lblInfo = new Label(infoPersonalizados);
        lblInfo.setStyle("-fx-font-size: 11.5px; -fx-text-fill: #64748B;");
        lblInfo.setWrapText(true);

        msgCard.getChildren().addAll(lblPergunta, lblResumo, lblInfo);

        Button btnCancelar = new Button("Cancelar");
        btnCancelar.getStyleClass().add("switch-btn-cancel");
        btnCancelar.setOnAction(e -> confirmStage.close());

        Button btnApenasSemValor = new Button("Apenas sem valores setados");
        btnApenasSemValor.setStyle("-fx-background-color: #EFF6FF; -fx-text-fill: #1D4ED8; -fx-border-color: #93C5FD; -fx-border-width: 1.2px; -fx-font-weight: bold; -fx-font-size: 12.5px; -fx-padding: 9px 14px; -fx-background-radius: 8px; -fx-border-radius: 8px; -fx-cursor: hand;");
        btnApenasSemValor.setOnAction(e -> {
            resultado.set(EscopoAplicacaoPadrao.APENAS_SEM_VALORES_SETADOS);
            confirmStage.close();
        });

        Button btnTodosProdutos = new Button("Para todos os produtos");
        btnTodosProdutos.getStyleClass().add("switch-btn-confirm");
        btnTodosProdutos.setOnAction(e -> {
            resultado.set(EscopoAplicacaoPadrao.TODOS_PRODUTOS);
            confirmStage.close();
        });

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox footer = new HBox(10, btnCancelar, spacer, btnApenasSemValor, btnTodosProdutos);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.getStyleClass().add("base-modal-footer");

        body.getChildren().addAll(msgCard, footer);
        root.getChildren().addAll(header, body);

        Scene scene = new Scene(root);
        var cssUrl = StockThresholdManager.class.getResource("/com/swstock/css/styles.css");
        if (cssUrl != null) {
            scene.getStylesheets().add(cssUrl.toExternalForm());
        }
        confirmStage.setScene(scene);
        confirmStage.sizeToScene();
        confirmStage.centerOnScreen();
        confirmStage.showAndWait();

        return Optional.ofNullable(resultado.get());
    }

    private static TextField criarCampoNumerico(int valorInicial) {
        TextField tf = new TextField(String.valueOf(valorInicial));
        tf.getStyleClass().add("modal-qty-field");
        tf.setPrefWidth(78);
        tf.setTextFormatter(new TextFormatter<>(change ->
                change.getControlNewText().matches("\\d{0,6}") ? change : null));
        return tf;
    }

    private static Button criarBotaoStepper(String texto, String styleClass) {
        Button btn = new Button(texto);
        btn.getStyleClass().add(styleClass);
        return btn;
    }

    private static HBox criarLinhaControleNivel(String titulo, String prefixo, String sufixo,
                                                String corTexto, String corFundo,
                                                Button btnMenos, TextField txtValor, Button btnMais) {
        Label tag = new Label(titulo);
        tag.setMinWidth(128);
        tag.setAlignment(Pos.CENTER);
        tag.setStyle("-fx-background-color: " + corFundo + "; -fx-text-fill: " + corTexto
                + "; -fx-font-weight: bold; -fx-font-size: 12px; -fx-padding: 5px 10px; -fx-background-radius: 12px;");

        Label lblPrefixo = new Label(prefixo);
        lblPrefixo.setMinWidth(66);
        lblPrefixo.setStyle("-fx-text-fill: #475569; -fx-font-size: 12px; -fx-font-weight: bold;");

        Label lblSufixo = new Label(sufixo);
        lblSufixo.setStyle("-fx-text-fill: #475569; -fx-font-size: 12px; -fx-font-weight: bold;");

        HBox row = new HBox(10, tag, lblPrefixo, btnMenos, txtValor, btnMais, lblSufixo);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private static int parseTextoLimite(String txt) {
        if (txt == null || txt.trim().isEmpty()) {
            return 0;
        }
        try {
            return sanitizarLimite(Integer.parseInt(txt.trim()));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
