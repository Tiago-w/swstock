package com.swstock.controller;

import com.swstock.database.FuncionarioDAO;
import com.swstock.database.HistoricoEstoqueDAO;
import com.swstock.database.ProdutoCorDAO;
import com.swstock.database.ProdutoDAO;
import com.swstock.database.ProdutoSubcategoriaDAO;
import com.swstock.model.Funcionario;
import com.swstock.model.HistoricoEstoque;
import com.swstock.model.Produto;
import com.swstock.model.ProdutoCor;
import com.swstock.model.ProdutoSubcategoria;
import com.swstock.service.ProductEnrichmentService;
import com.swstock.util.DialogHelper;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Bounds;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;

import java.text.Normalizer;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Controlador para o modal de detalhes, edição, variações de cores e histórico de estoque do produto.
 */
public class ProductDetailController {

    private static final Logger LOGGER = Logger.getLogger(ProductDetailController.class.getName());
    private static final DateTimeFormatter DATE_DISPLAY_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @FXML private StackPane rootStackPane;
    @FXML private Label lblModalNome;
    @FXML private Label lblModalCodigo;
    @FXML private Label lblAutoSaveStatus;
    @FXML private Button btnResponsavelSessao;

    // Seletor rápido obrigatório de quem realizou a alteração
    @FXML private VBox boxQuickOperator;
    @FXML private FlowPane flowOperadoresRapidos;
    @FXML private Label lblStatusResponsavelEdicao;
    @FXML private Button btnSalvar;
    @FXML private Button btnExcluirProduto;

    @FXML private TabPane tabPanePrincipal;
    @FXML private TextField txtQuantidade;
    @FXML private Button btnDecrement;
    @FXML private Button btnIncrement;
    @FXML private Label lblEstoqueInicial;
    @FXML private Label lblQuantidadeDesc;

    @FXML private Button btnCorAtual;
    @FXML private HBox boxCorAtualTrigger;
    @FXML private Label lblCorAtualValor;
    @FXML private Button btnAdicionarCor;
    @FXML private Button btnVerCores;

    @FXML private Button btnSubcategoriaAtual;
    @FXML private HBox boxSubcategoriaAtualTrigger;
    @FXML private Label lblSubcategoriaAtualValor;
    @FXML private CheckBox chkPossuiSubcategorias;
    @FXML private Button btnAdicionarSubcategoria;
    @FXML private Button btnVerSubcategorias;

    // Dropdown inline em cena (zero PopupWindow nativo)
    @FXML private Pane dropdownBackdrop;
    @FXML private VBox dropdownOverlay;
    @FXML private TextField txtDropdownFiltro;
    @FXML private ListView<DropdownItem> lvDropdownOpcoes;

    @FXML private HBox boxLoadingWeb;
    @FXML private Label lblLoadingWebText;
    @FXML private Label lblDeltaEstoque;

    // Limites individuais de cores de estoque por produto ou cor selecionada (Verde / Laranja / Vermelho)
    @FXML private Label lblTituloLimitesEstoque;
    @FXML private Label lblHintLimitesProduto;
    @FXML private CheckBox chkLimitesPersonalizados;
    @FXML private Label lblStatusLimitesProduto;
    @FXML private Button btnVoltarPadraoLimites;
    @FXML private TextField txtLimiteBom;
    @FXML private TextField txtLimiteBaixo;
    @FXML private TextField txtLimiteRuim;
    @FXML private Label lblBadgeLimiteBom;
    @FXML private Label lblBadgeLimiteBaixo;
    @FXML private Label lblBadgeLimiteRuim;
    private boolean isUpdatingLimites = false;

    @FXML private TextField txtNome;
    @FXML private TextField txtCodigoLoja;
    @FXML private TextField txtGrupo;
    @FXML private TextField txtSubcategoria;
    @FXML private TextField txtPrecoVista;
    @FXML private TextField txtPrecoPrazo;
    @FXML private TextField txtLocalizacao;
    @FXML private Button btnVerLocalMapa;
    @FXML private TextField txtUrlImagem;

    @FXML private ImageView imgProduto;
    @FXML private Label lblFotoPlaceholder;
    @FXML private HBox boxImageNav;
    @FXML private Label lblFotoCounter;
    @FXML private TextArea txtDescricaoBreve;
    @FXML private Button btnBuscarWebNome;

    // Componentes da Aba de Histórico de Movimentações & Calendário
    @FXML private DatePicker dpFiltroData;
    @FXML private Label lblFiltroHistoricoStatus;
    @FXML private Label lblTotalAdicionado;
    @FXML private Label lblTotalSubtraido;
    @FXML private Label lblSaldoAtualHistorico;

    @FXML private TableView<HistoricoEstoque> tblHistorico;
    @FXML private TableColumn<HistoricoEstoque, String> colDataHora;
    @FXML private TableColumn<HistoricoEstoque, String> colTipo;
    @FXML private TableColumn<HistoricoEstoque, String> colQtdAlterada;
    @FXML private TableColumn<HistoricoEstoque, String> colSaldo;
    @FXML private TableColumn<HistoricoEstoque, String> colResponsavel;
    @FXML private TableColumn<HistoricoEstoque, String> colMotivo;

    private Produto produto;
    private ProdutoDAO produtoDAO;
    private HistoricoEstoqueDAO historicoEstoqueDAO;
    private ProdutoCorDAO produtoCorDAO = new ProdutoCorDAO();
    private ProdutoSubcategoriaDAO produtoSubcategoriaDAO = new ProdutoSubcategoriaDAO();
    private FuncionarioDAO funcionarioDAO;
    private final ToggleGroup toggleGroupOperadores = new ToggleGroup();
    private String responsavelEdicaoSelecionado = null;
    private record DropdownItem(int originalIndex, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    private enum DropdownTipo {
        NENHUM, COR, SUBCATEGORIA
    }

    private final ObservableList<HistoricoEstoque> historicoList = FXCollections.observableArrayList();
    private final List<ProdutoCor> todasCoresDoProduto = new ArrayList<>();
    private final ObservableList<ProdutoCor> coresDoProduto = FXCollections.observableArrayList();
    private final ObservableList<ProdutoSubcategoria> subcategoriasDoProduto = FXCollections.observableArrayList();
    private final ObservableList<String> corOpcoesLabels = FXCollections.observableArrayList();
    private final ObservableList<String> subcategoriaOpcoesLabels = FXCollections.observableArrayList();
    private final List<DropdownItem> dropdownTodosItens = new ArrayList<>();
    private final ObservableList<DropdownItem> dropdownItensFiltrados = FXCollections.observableArrayList();
    private DropdownTipo dropdownAberto = DropdownTipo.NENHUM;
    private int indiceCorSelecionada = 0;
    private int indiceSubcategoriaSelecionada = 0;
    private ProdutoCor corAtiva = null;
    private ProdutoSubcategoria subcategoriaAtiva = null;

    private Runnable onUpdateCallback;
    private java.util.function.Consumer<String> onOpenMapCallback;
    private Stage stage;
    private int estoqueInicial = 0;
    private int estoqueInicialProduto = 0;
    private int estoqueInicialCor = 0;
    private int estoqueInicialSubcategoria = 0;

    private final ProductEnrichmentService enrichmentService = new ProductEnrichmentService();
    private List<String> imagensEncontradas = new ArrayList<>();
    private int indiceImagemAtual = 0;
    private boolean isUpdatingProgrammatically = false;

    @FXML
    public void initialize() {
        com.swstock.util.DeadKeyHelper.attach(txtNome);
        com.swstock.util.DeadKeyHelper.attach(txtGrupo);
        if (txtSubcategoria != null) com.swstock.util.DeadKeyHelper.attach(txtSubcategoria);
        com.swstock.util.DeadKeyHelper.attach(txtLocalizacao);
        com.swstock.util.DeadKeyHelper.attach(txtDescricaoBreve);

        txtUrlImagem.textProperty().addListener((obs, oldVal, newVal) -> {
            carregarImagem(newVal);
        });

        configurarBadgeResponsavel();
        configurarSeletorOperadoresRapidos();
        configurarCampoQuantidade();
        configurarLimitesEstoqueProduto();
        configurarTabelaHistorico();
        configurarDropdownInline();
        configurarSeletorCores();
        configurarSeletorSubcategorias();
    }

    private void configurarLimitesEstoqueProduto() {
        java.util.function.Consumer<TextField> aplicarFiltroNumerico = tf -> {
            if (tf != null) {
                tf.setTextFormatter(new TextFormatter<>(change ->
                        change.getControlNewText().matches("\\d{0,6}") ? change : null));
            }
        };
        aplicarFiltroNumerico.accept(txtLimiteBom);
        aplicarFiltroNumerico.accept(txtLimiteBaixo);
        aplicarFiltroNumerico.accept(txtLimiteRuim);

        // Cada um dos 3 campos (Verde, Laranja e Vermelho) é alterado separadamente,
        // sem sobrescrever os outros dois ao digitar.
        Runnable onCampoEditado = () -> {
            if (isUpdatingLimites) return;
            isUpdatingLimites = true;
            try {
                if (chkLimitesPersonalizados != null) {
                    chkLimitesPersonalizados.setSelected(true);
                }
            } finally {
                isUpdatingLimites = false;
            }
            atualizarVisualLimitesProduto();
        };

        if (txtLimiteBom != null) {
            txtLimiteBom.textProperty().addListener((obs, o, n) -> onCampoEditado.run());
        }
        if (txtLimiteBaixo != null) {
            txtLimiteBaixo.textProperty().addListener((obs, o, n) -> onCampoEditado.run());
        }
        if (txtLimiteRuim != null) {
            txtLimiteRuim.textProperty().addListener((obs, o, n) -> onCampoEditado.run());
        }

        if (chkLimitesPersonalizados != null) {
            chkLimitesPersonalizados.selectedProperty().addListener((obs, oldVal, newVal) -> {
                if (isUpdatingLimites) return;
                if (!Boolean.TRUE.equals(newVal)) {
                    preencherCamposLimitesComHeranca();
                } else {
                    atualizarVisualLimitesProduto();
                }
            });
        }
    }

    @FXML
    private void handleVoltarPadraoLimites() {
        isUpdatingLimites = true;
        try {
            if (chkLimitesPersonalizados != null) {
                chkLimitesPersonalizados.setSelected(false);
            }
        } finally {
            isUpdatingLimites = false;
        }
        preencherCamposLimitesComHeranca();
    }

    private void carregarLimitesEstoqueProduto() {
        com.swstock.util.StockThresholdManager tm = com.swstock.util.StockThresholdManager.getInstance();
        boolean editandoCor = corAtiva != null;
        boolean personalizado;
        int r, b, bom;

        if (editandoCor) {
            personalizado = corAtiva.hasLimiteEstoquePersonalizado();
            r = tm.getLimiteRuimEfetivo(corAtiva, produto);
            b = tm.getLimiteBaixoEfetivo(corAtiva, produto);
            bom = tm.getLimiteBomEfetivo(corAtiva, produto);
        } else {
            personalizado = produto != null && produto.hasLimiteEstoquePersonalizado();
            r = personalizado ? tm.getLimiteRuimEfetivo(produto) : tm.getLimiteEstoqueRuim();
            b = personalizado ? tm.getLimiteBaixoEfetivo(produto) : tm.getLimiteEstoqueBaixo();
            bom = personalizado ? tm.getLimiteBomEfetivo(produto) : tm.getLimiteEstoqueBom();
        }

        isUpdatingLimites = true;
        try {
            if (lblTituloLimitesEstoque != null) {
                if (editandoCor) {
                    String nomeSubCor = obterNomeSubcategoriaEfetiva(corAtiva);
                    String rotuloCor = nomeSubCor != null
                            ? (corAtiva.getNomeCor() + " - " + nomeSubCor)
                            : corAtiva.getNomeCor();
                    lblTituloLimitesEstoque.setText("NÍVEIS DE ESTOQUE DA COR: " + rotuloCor + " (VERDE / LARANJA / VERMELHO)");
                } else {
                    lblTituloLimitesEstoque.setText("NÍVEIS DE ESTOQUE DESTE PRODUTO (VERDE / LARANJA / VERMELHO)");
                }
            }
            if (chkLimitesPersonalizados != null) {
                chkLimitesPersonalizados.setText(editandoCor
                        ? "Definir limites próprios para a cor '" + corAtiva.getNomeCor() + "' (sobrescreve o limite do produto)"
                        : "Definir limites próprios para este produto (sobrescreve o padrão global)");
                chkLimitesPersonalizados.setSelected(personalizado);
            }
            if (lblHintLimitesProduto != null) {
                boolean mostrarHint = !editandoCor && (!todasCoresDoProduto.isEmpty() || !subcategoriasDoProduto.isEmpty());
                lblHintLimitesProduto.setVisible(mostrarHint);
                lblHintLimitesProduto.setManaged(mostrarHint);
            }
            if (txtLimiteRuim != null) txtLimiteRuim.setText(String.valueOf(r));
            if (txtLimiteBaixo != null) txtLimiteBaixo.setText(String.valueOf(b));
            if (txtLimiteBom != null) txtLimiteBom.setText(String.valueOf(bom));
        } finally {
            isUpdatingLimites = false;
        }
        atualizarVisualLimitesProduto();
    }

    private void preencherCamposLimitesComHeranca() {
        com.swstock.util.StockThresholdManager tm = com.swstock.util.StockThresholdManager.getInstance();
        int r, b, bom;
        if (corAtiva != null) {
            r = tm.getLimiteRuimEfetivo(produto);
            b = tm.getLimiteBaixoEfetivo(produto);
            bom = tm.getLimiteBomEfetivo(produto);
        } else {
            r = tm.getLimiteEstoqueRuim();
            b = tm.getLimiteEstoqueBaixo();
            bom = tm.getLimiteEstoqueBom();
        }
        isUpdatingLimites = true;
        try {
            if (txtLimiteRuim != null) txtLimiteRuim.setText(String.valueOf(r));
            if (txtLimiteBaixo != null) txtLimiteBaixo.setText(String.valueOf(b));
            if (txtLimiteBom != null) txtLimiteBom.setText(String.valueOf(bom));
        } finally {
            isUpdatingLimites = false;
        }
        atualizarVisualLimitesProduto();
    }

    private void atualizarVisualLimitesProduto() {
        boolean editandoCor = corAtiva != null;
        boolean personalizado = chkLimitesPersonalizados != null && chkLimitesPersonalizados.isSelected();
        if (lblStatusLimitesProduto != null) {
            if (personalizado) {
                lblStatusLimitesProduto.setText(editandoCor ? "Personalizado nesta cor" : "Personalizado neste produto");
                lblStatusLimitesProduto.setStyle("-fx-background-color: #DBEAFE; -fx-text-fill: #1D4ED8; -fx-font-size: 11px; -fx-font-weight: bold; -fx-padding: 3px 10px; -fx-background-radius: 12px;");
            } else {
                String txtPadrao = editandoCor
                        ? ((produto != null && produto.hasLimiteEstoquePersonalizado()) ? "Herdando do Produto" : "Usando Padrão Global")
                        : "Usando Padrão Global";
                lblStatusLimitesProduto.setText(txtPadrao);
                lblStatusLimitesProduto.setStyle("-fx-background-color: #F1F5F9; -fx-text-fill: #475569; -fx-font-size: 11px; -fx-font-weight: bold; -fx-padding: 3px 10px; -fx-background-radius: 12px;");
            }
        }
        if (btnVoltarPadraoLimites != null) {
            btnVoltarPadraoLimites.setText(editandoCor ? "Herdar do Produto" : "Voltar ao Padrão");
            btnVoltarPadraoLimites.setVisible(personalizado);
            btnVoltarPadraoLimites.setManaged(personalizado);
        }

        boolean algumVazio = (txtLimiteRuim == null || txtLimiteRuim.getText().trim().isEmpty())
                || (txtLimiteBaixo == null || txtLimiteBaixo.getText().trim().isEmpty())
                || (txtLimiteBom == null || txtLimiteBom.getText().trim().isEmpty());
        if (algumVazio) {
            if (lblBadgeLimiteBom != null) lblBadgeLimiteBom.setText("—");
            if (lblBadgeLimiteBaixo != null) lblBadgeLimiteBaixo.setText("—");
            if (lblBadgeLimiteRuim != null) lblBadgeLimiteRuim.setText("—");
            return;
        }

        int r = parseLimiteCampo(txtLimiteRuim, 0);
        int b = parseLimiteCampo(txtLimiteBaixo, 0);
        int bom = parseLimiteCampo(txtLimiteBom, 1);

        if (b < r || bom <= b) {
            if (lblBadgeLimiteBom != null) lblBadgeLimiteBom.setText(bom <= b ? "Deve ser > " + b : "≥ " + bom + " un.");
            if (lblBadgeLimiteBaixo != null) lblBadgeLimiteBaixo.setText(b < r ? "Deve ser ≥ " + r : "até " + b + " un.");
            if (lblBadgeLimiteRuim != null) lblBadgeLimiteRuim.setText(r == 0 ? "0 un." : ("0–" + r + " un."));
            return;
        }

        if (lblBadgeLimiteBom != null) {
            lblBadgeLimiteBom.setText("≥ " + bom + " un.");
        }
        if (lblBadgeLimiteBaixo != null) {
            int fimLaranja = bom - 1;
            if (fimLaranja > r) {
                int inicio = r + 1;
                lblBadgeLimiteBaixo.setText(inicio == fimLaranja ? (fimLaranja + " un.") : (inicio + "–" + fimLaranja + " un."));
            } else {
                lblBadgeLimiteBaixo.setText("Desativado");
            }
        }
        if (lblBadgeLimiteRuim != null) {
            lblBadgeLimiteRuim.setText(r == 0 ? "0 un." : ("0–" + r + " un."));
        }
    }

    private int parseLimiteCampo(TextField tf, int fallback) {
        if (tf == null || tf.getText() == null || tf.getText().trim().isEmpty()) {
            return fallback;
        }
        try {
            return com.swstock.util.StockThresholdManager.sanitizarLimite(Integer.parseInt(tf.getText().trim()));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private void aplicarLimitesEstoqueNoProduto() {
        if (produto == null) return;
        if (chkLimitesPersonalizados != null && chkLimitesPersonalizados.isSelected()) {
            int r = parseLimiteCampo(txtLimiteRuim, com.swstock.util.StockThresholdManager.DEFAULT_LIMITE_ESTOQUE_RUIM);
            int b = Math.max(r, parseLimiteCampo(txtLimiteBaixo, com.swstock.util.StockThresholdManager.DEFAULT_LIMITE_ESTOQUE_BAIXO));
            int bom = Math.max(b + 1, parseLimiteCampo(txtLimiteBom, b + 1));
            produto.setLimiteEstoqueRuim(r);
            produto.setLimiteEstoqueBaixo(b);
            produto.setLimiteEstoqueBom(bom);
        } else {
            produto.setLimiteEstoqueRuim(null);
            produto.setLimiteEstoqueBaixo(null);
            produto.setLimiteEstoqueBom(null);
        }
    }

    private void aplicarLimitesEstoqueNaCorAtiva() throws SQLException {
        if (corAtiva == null || corAtiva.getId() == null) return;
        Integer r = null;
        Integer b = null;
        Integer bom = null;
        if (chkLimitesPersonalizados != null && chkLimitesPersonalizados.isSelected()) {
            int rv = parseLimiteCampo(txtLimiteRuim, com.swstock.util.StockThresholdManager.DEFAULT_LIMITE_ESTOQUE_RUIM);
            int bv = Math.max(rv, parseLimiteCampo(txtLimiteBaixo, com.swstock.util.StockThresholdManager.DEFAULT_LIMITE_ESTOQUE_BAIXO));
            int gv = Math.max(bv + 1, parseLimiteCampo(txtLimiteBom, bv + 1));
            r = rv;
            b = bv;
            bom = gv;
        }
        produtoCorDAO.updateLimitesEstoque(corAtiva.getId(), bom, b, r);
        corAtiva.setLimiteEstoqueRuim(r);
        corAtiva.setLimiteEstoqueBaixo(b);
        corAtiva.setLimiteEstoqueBom(bom);
    }

    private void configurarSeletorOperadoresRapidos() {
        toggleGroupOperadores.selectedToggleProperty().addListener((obs, oldToggle, newToggle) -> {
            if (newToggle instanceof ToggleButton tb && tb.getUserData() instanceof String nomeOp && !nomeOp.isBlank()) {
                this.responsavelEdicaoSelecionado = nomeOp.trim();
            } else {
                this.responsavelEdicaoSelecionado = null;
            }
            atualizarEstadoBotaoSalvar();
        });
        carregarOperadoresRapidos();
        resetarSelecaoResponsavel();
    }

    /**
     * Popula a faixa de botões rápidos (1 clique) com os operadores/vendedores cadastrados.
     * Sempre inicia sem seleção (estado padrão travado) para impedir salvamentos sem identificar quem editou.
     */
    public void carregarOperadoresRapidos() {
        if (flowOperadoresRapidos == null) return;

        flowOperadoresRapidos.getChildren().clear();
        toggleGroupOperadores.getToggles().clear();

        List<String> operadores = new ArrayList<>();
        try {
            FuncionarioDAO dao = this.funcionarioDAO != null
                    ? this.funcionarioDAO
                    : (produtoDAO != null && produtoDAO.getDatabaseManager() != null
                        ? new FuncionarioDAO(produtoDAO.getDatabaseManager())
                        : new FuncionarioDAO());
            for (Funcionario f : dao.findAll()) {
                if (f.getNome() != null && !f.getNome().trim().isEmpty()) {
                    String label = f.getNome().trim();
                    if (f.getNumero() != null && !f.getNumero().trim().isEmpty()) {
                        label += " (" + f.getNumero().trim() + ")";
                    }
                    operadores.add(label);
                }
            }
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Não foi possível carregar lista de operadores para seleção rápida.", e);
        }

        if (operadores.isEmpty()) {
            operadores.add("Administrador");
        }

        for (String op : operadores) {
            ToggleButton chip = new ToggleButton(op);
            chip.setUserData(op);
            chip.setToggleGroup(toggleGroupOperadores);
            chip.getStyleClass().add("quick-operator-chip");
            chip.setFocusTraversable(false);
            flowOperadoresRapidos.getChildren().add(chip);
        }

        resetarSelecaoResponsavel();
    }

    /**
     * Reseta a seleção do responsável para o estado padrão (nenhum selecionado) e trava o botão Salvar.
     */
    public void resetarSelecaoResponsavel() {
        toggleGroupOperadores.selectToggle(null);
        this.responsavelEdicaoSelecionado = null;
        atualizarEstadoBotaoSalvar();
    }

    /**
     * Seleciona programaticamente um operador pelo rótulo (ou limpa se nulo/vazio).
     */
    public void selecionarOperadorRapido(String operador) {
        if (operador == null || operador.isBlank()) {
            resetarSelecaoResponsavel();
            return;
        }
        String alvo = operador.trim();
        for (Toggle t : toggleGroupOperadores.getToggles()) {
            if (t instanceof ToggleButton tb && alvo.equalsIgnoreCase(String.valueOf(tb.getUserData()))) {
                toggleGroupOperadores.selectToggle(tb);
                return;
            }
        }
    }

    public String getResponsavelEdicaoSelecionado() {
        return responsavelEdicaoSelecionado;
    }

    private void atualizarEstadoBotaoSalvar() {
        boolean selecionado = responsavelEdicaoSelecionado != null && !responsavelEdicaoSelecionado.isBlank();

        if (btnSalvar != null) {
            btnSalvar.setDisable(!selecionado);
        }

        if (boxQuickOperator != null) {
            boxQuickOperator.getStyleClass().removeAll("quick-operator-strip-pending", "quick-operator-strip-selected");
            boxQuickOperator.getStyleClass().add(selecionado ? "quick-operator-strip-selected" : "quick-operator-strip-pending");
        }

        if (lblStatusResponsavelEdicao != null) {
            lblStatusResponsavelEdicao.getStyleClass().removeAll("operator-lock-pill-pending", "operator-lock-pill-ok");
            if (selecionado) {
                lblStatusResponsavelEdicao.setText("✓ Selecionado: " + responsavelEdicaoSelecionado);
                lblStatusResponsavelEdicao.getStyleClass().add("operator-lock-pill-ok");
            } else {
                lblStatusResponsavelEdicao.setText("Selecione quem editou para liberar Salvar");
                lblStatusResponsavelEdicao.getStyleClass().add("operator-lock-pill-pending");
            }
        }
    }

    private Optional<String> obterResponsavelAuxiliar(String titulo, String header) {
        if (responsavelEdicaoSelecionado != null && !responsavelEdicaoSelecionado.isBlank()) {
            return Optional.of(responsavelEdicaoSelecionado.trim());
        }
        return DialogHelper.solicitarResponsavelComBotoesRapidos(
                tabPanePrincipal != null && tabPanePrincipal.getScene() != null ? tabPanePrincipal.getScene().getWindow() : stage,
                titulo,
                header,
                "Confirmar Alteração",
                produtoDAO != null ? produtoDAO.getDatabaseManager() : null
        );
    }

    private void configurarBadgeResponsavel() {
        if (btnResponsavelSessao != null) {
            btnResponsavelSessao.setText("👤 Responsável: " + com.swstock.util.SessionManager.getInstance().getResponsavelAtual());
            com.swstock.util.SessionManager.getInstance().responsavelAtualProperty().addListener((obs, oldVal, newVal) -> {
                btnResponsavelSessao.setText("👤 Responsável: " + (newVal != null ? newVal : "Administrador"));
            });
        }
    }

    @FXML
    private void handleTrocarResponsavel() {
        javafx.stage.Window owner = stage != null ? stage : (btnResponsavelSessao != null && btnResponsavelSessao.getScene() != null ? btnResponsavelSessao.getScene().getWindow() : null);
        com.swstock.util.SessionManager.getInstance().trocarResponsavel(owner);
    }

    private void configurarDropdownInline() {
        if (boxCorAtualTrigger != null && btnCorAtual != null) {
            boxCorAtualTrigger.prefWidthProperty().bind(btnCorAtual.widthProperty().subtract(22));
        }
        if (boxSubcategoriaAtualTrigger != null && btnSubcategoriaAtual != null) {
            boxSubcategoriaAtualTrigger.prefWidthProperty().bind(btnSubcategoriaAtual.widthProperty().subtract(22));
        }

        if (dropdownBackdrop != null) {
            dropdownBackdrop.setOnMousePressed(e -> {
                fecharDropdownInline();
                e.consume();
            });
        }

        if (lvDropdownOpcoes != null) {
            lvDropdownOpcoes.setItems(dropdownItensFiltrados);
            lvDropdownOpcoes.setCellFactory(listView -> new ListCell<>() {
                @Override
                protected void updateItem(DropdownItem item, boolean empty) {
                    super.updateItem(item, empty);
                    if (empty || item == null) {
                        setText(null);
                        setStyle("");
                    } else {
                        boolean ativo = (dropdownAberto == DropdownTipo.COR && item.originalIndex() == indiceCorSelecionada)
                                || (dropdownAberto == DropdownTipo.SUBCATEGORIA && item.originalIndex() == indiceSubcategoriaSelecionada);
                        setText(ativo ? "✓  " + item.label() : item.label());
                        setStyle(ativo ? "-fx-font-weight: bold; -fx-text-fill: #0D47A1;" : "");
                    }
                }

                {
                    setOnMouseClicked(ev -> {
                        if (!isEmpty() && getItem() != null) {
                            confirmarItemDropdownInline(getItem());
                            ev.consume();
                        }
                    });
                }
            });

            lvDropdownOpcoes.addEventFilter(KeyEvent.KEY_PRESSED, ev -> {
                if (ev.getCode() == KeyCode.ESCAPE) {
                    fecharDropdownInline();
                    ev.consume();
                } else if (ev.getCode() == KeyCode.ENTER) {
                    DropdownItem selected = lvDropdownOpcoes.getSelectionModel().getSelectedItem();
                    if (selected == null && !dropdownItensFiltrados.isEmpty()) {
                        selected = dropdownItensFiltrados.get(0);
                    }
                    if (selected != null) {
                        confirmarItemDropdownInline(selected);
                    }
                    ev.consume();
                }
            });
        }

        if (txtDropdownFiltro != null) {
            txtDropdownFiltro.textProperty().addListener((obs, oldVal, newVal) -> aplicarFiltroDropdownInline(newVal));
            txtDropdownFiltro.addEventFilter(KeyEvent.KEY_PRESSED, ev -> {
                if (ev.getCode() == KeyCode.ESCAPE) {
                    fecharDropdownInline();
                    ev.consume();
                } else if (ev.getCode() == KeyCode.ENTER) {
                    DropdownItem selected = lvDropdownOpcoes != null ? lvDropdownOpcoes.getSelectionModel().getSelectedItem() : null;
                    if (selected == null && !dropdownItensFiltrados.isEmpty()) {
                        selected = dropdownItensFiltrados.get(0);
                    }
                    if (selected != null) {
                        confirmarItemDropdownInline(selected);
                    }
                    ev.consume();
                } else if (ev.getCode() == KeyCode.DOWN && lvDropdownOpcoes != null && !dropdownItensFiltrados.isEmpty()) {
                    lvDropdownOpcoes.requestFocus();
                    if (lvDropdownOpcoes.getSelectionModel().getSelectedIndex() < 0) {
                        lvDropdownOpcoes.getSelectionModel().select(0);
                    }
                    ev.consume();
                }
            });
        }

        if (tabPanePrincipal != null) {
            tabPanePrincipal.getSelectionModel().selectedItemProperty().addListener((obs, oldTab, newTab) -> fecharDropdownInline());
        }

        if (rootStackPane != null) {
            rootStackPane.widthProperty().addListener((obs, o, n) -> fecharDropdownInline());
            rootStackPane.heightProperty().addListener((obs, o, n) -> fecharDropdownInline());
        }
    }

    @FXML
    private void handleToggleDropdownCor() {
        abrirDropdownInline(btnCorAtual, DropdownTipo.COR, corOpcoesLabels, indiceCorSelecionada);
    }

    @FXML
    private void handleToggleDropdownSubcategoria() {
        abrirDropdownInline(btnSubcategoriaAtual, DropdownTipo.SUBCATEGORIA, subcategoriaOpcoesLabels, indiceSubcategoriaSelecionada);
    }

    private void abrirDropdownInline(Button anchor, DropdownTipo tipo, List<String> opcoes, int selectedIdx) {
        if (dropdownOverlay == null || dropdownBackdrop == null || lvDropdownOpcoes == null || rootStackPane == null || anchor == null) {
            return;
        }
        if (dropdownAberto == tipo && dropdownOverlay.isVisible()) {
            fecharDropdownInline();
            return;
        }

        dropdownAberto = tipo;
        dropdownTodosItens.clear();
        for (int i = 0; i < opcoes.size(); i++) {
            dropdownTodosItens.add(new DropdownItem(i, opcoes.get(i)));
        }

        boolean mostrarBusca = opcoes.size() > 5;
        if (txtDropdownFiltro != null) {
            txtDropdownFiltro.setVisible(mostrarBusca);
            txtDropdownFiltro.setManaged(mostrarBusca);
            txtDropdownFiltro.setPromptText(tipo == DropdownTipo.COR ? "Filtrar cor..." : "Filtrar subcategoria...");
            txtDropdownFiltro.clear();
        }
        aplicarFiltroDropdownInline("");

        double rootW = rootStackPane.getWidth() > 0 ? rootStackPane.getWidth() : 1080.0;
        double rootH = rootStackPane.getHeight() > 0 ? rootStackPane.getHeight() : 800.0;
        double anchorW = anchor.getWidth() > 0 ? anchor.getWidth() : 280.0;
        double popupW = Math.max(260.0, Math.min(440.0, Math.max(anchorW, 300.0)));
        double listH = Math.min(270.0, Math.max(46.0, opcoes.size() * 34.0 + 8.0));
        double totalPopupH = listH + (mostrarBusca ? 54.0 : 18.0);

        dropdownOverlay.setPrefWidth(popupW);
        dropdownOverlay.setMaxWidth(popupW);
        dropdownOverlay.setPrefHeight(totalPopupH);
        dropdownOverlay.setMaxHeight(totalPopupH);
        lvDropdownOpcoes.setPrefHeight(listH);
        lvDropdownOpcoes.setMaxHeight(listH);

        Bounds anchorScene = anchor.localToScene(anchor.getBoundsInLocal());
        Bounds anchorInRoot = anchorScene != null ? rootStackPane.sceneToLocal(anchorScene) : null;
        double popupX = 24.0;
        double popupY = 180.0;
        if (anchorInRoot != null) {
            popupX = anchorInRoot.getMinX();
            popupY = anchorInRoot.getMaxY() + 4.0;
            if (popupX + popupW > rootW - 12.0) {
                popupX = Math.max(12.0, rootW - popupW - 12.0);
            }
            if (popupY + totalPopupH > rootH - 12.0) {
                popupY = Math.max(12.0, anchorInRoot.getMinY() - totalPopupH - 4.0);
            }
        }

        dropdownOverlay.setTranslateX(popupX);
        dropdownOverlay.setTranslateY(popupY);

        dropdownBackdrop.setVisible(true);
        dropdownBackdrop.setManaged(true);
        dropdownOverlay.setVisible(true);
        dropdownOverlay.setManaged(true);
        dropdownBackdrop.toFront();
        dropdownOverlay.toFront();

        if (selectedIdx >= 0 && selectedIdx < dropdownItensFiltrados.size()) {
            lvDropdownOpcoes.getSelectionModel().select(selectedIdx);
            lvDropdownOpcoes.scrollTo(selectedIdx);
        } else {
            lvDropdownOpcoes.getSelectionModel().clearSelection();
        }

        Platform.runLater(() -> {
            if (mostrarBusca && txtDropdownFiltro != null) {
                txtDropdownFiltro.requestFocus();
            } else {
                lvDropdownOpcoes.requestFocus();
            }
        });
    }

    private void aplicarFiltroDropdownInline(String termo) {
        String filtro = termo != null ? stripAccents(termo).toLowerCase().trim() : "";
        dropdownItensFiltrados.clear();
        for (DropdownItem item : dropdownTodosItens) {
            if (filtro.isEmpty() || stripAccents(item.label()).toLowerCase().contains(filtro)) {
                dropdownItensFiltrados.add(item);
            }
        }
        if (lvDropdownOpcoes != null) {
            if (!filtro.isEmpty() && !dropdownItensFiltrados.isEmpty()) {
                lvDropdownOpcoes.getSelectionModel().select(0);
            }
            lvDropdownOpcoes.refresh();
        }
    }

    private void confirmarItemDropdownInline(DropdownItem item) {
        if (item == null) {
            fecharDropdownInline();
            return;
        }
        DropdownTipo tipo = this.dropdownAberto;
        int idx = item.originalIndex();
        fecharDropdownInline();

        try {
            if (tipo == DropdownTipo.COR) {
                selecionarCorPorIndice(idx);
            } else if (tipo == DropdownTipo.SUBCATEGORIA) {
                selecionarSubcategoriaPorIndice(idx);
            }
        } catch (Throwable t) {
            LOGGER.log(Level.SEVERE, "Erro ao aplicar seleção no dropdown inline (" + tipo + ", idx=" + idx + ").", t);
        }
    }

    public void fecharDropdownInline() {
        dropdownAberto = DropdownTipo.NENHUM;
        if (dropdownOverlay != null) {
            dropdownOverlay.setVisible(false);
            dropdownOverlay.setManaged(false);
        }
        if (dropdownBackdrop != null) {
            dropdownBackdrop.setVisible(false);
            dropdownBackdrop.setManaged(false);
        }
    }

    public boolean isDropdownInlineAberto() {
        return dropdownOverlay != null && dropdownOverlay.isVisible();
    }

    public List<String> getCorOpcoesLabels() {
        return new ArrayList<>(corOpcoesLabels);
    }

    public int getIndiceCorSelecionada() {
        return indiceCorSelecionada;
    }

    public List<String> getSubcategoriaOpcoesLabels() {
        return new ArrayList<>(subcategoriaOpcoesLabels);
    }

    public int getIndiceSubcategoriaSelecionada() {
        return indiceSubcategoriaSelecionada;
    }

    public ProdutoCor getCorAtiva() {
        return corAtiva;
    }

    public ProdutoSubcategoria getSubcategoriaAtiva() {
        return subcategoriaAtiva;
    }

    public void selecionarCorPorIndice(int idx) {
        if (corOpcoesLabels.isEmpty()) {
            indiceCorSelecionada = 0;
            atualizarTextoBotaoCor("Nenhuma Cor (Estoque Geral)");
            selecionarCorAtiva(null);
            return;
        }
        if (idx < 0 || idx >= corOpcoesLabels.size()) {
            return;
        }
        this.indiceCorSelecionada = idx;
        String label = corOpcoesLabels.get(idx);
        atualizarTextoBotaoCor(label);

        ProdutoCor escolhida = (idx > 0 && idx <= coresDoProduto.size())
                ? coresDoProduto.get(idx - 1)
                : null;
        com.swstock.Launcher.logDiagnostico("Cor selecionada: idx=" + idx + " -> " + label);
        selecionarCorAtiva(escolhida);
    }

    public void selecionarSubcategoriaPorIndice(int idx) {
        if (subcategoriaOpcoesLabels.isEmpty()) {
            indiceSubcategoriaSelecionada = 0;
            atualizarTextoBotaoSubcategoria("Nenhuma Subcategoria (Estoque Geral)");
            selecionarSubcategoriaAtiva(null);
            return;
        }
        if (idx < 0 || idx >= subcategoriaOpcoesLabels.size()) {
            return;
        }
        this.indiceSubcategoriaSelecionada = idx;
        String label = subcategoriaOpcoesLabels.get(idx);
        atualizarTextoBotaoSubcategoria(label);

        ProdutoSubcategoria escolhida = (idx > 0 && idx <= subcategoriasDoProduto.size())
                ? subcategoriasDoProduto.get(idx - 1)
                : null;
        com.swstock.Launcher.logDiagnostico("Subcategoria selecionada: idx=" + idx + " -> " + label);
        selecionarSubcategoriaAtiva(escolhida);
    }

    private void atualizarTextoBotaoCor(String texto) {
        String valor = (texto != null && !texto.isBlank()) ? texto : "Nenhuma Cor (Estoque Geral)";
        if (lblCorAtualValor != null) {
            lblCorAtualValor.setText(valor);
        }
        if (btnCorAtual != null) {
            btnCorAtual.setText(valor);
        }
    }

    private void atualizarTextoBotaoSubcategoria(String texto) {
        String valor = (texto != null && !texto.isBlank()) ? texto : "Nenhuma Subcategoria (Estoque Geral)";
        if (lblSubcategoriaAtualValor != null) {
            lblSubcategoriaAtualValor.setText(valor);
        }
        if (btnSubcategoriaAtual != null) {
            btnSubcategoriaAtual.setText(valor);
        }
    }

    private long lastKeyCorTime = 0;
    private String typedPrefixCor = "";

    private void configurarSeletorCores() {
        if (btnCorAtual != null) {
            btnCorAtual.addEventFilter(KeyEvent.KEY_PRESSED, this::handleKeyNavigationCor);
        }

        // Captura global no modal: permite pressionar 'v' (ou outra letra) para alternar cores
        // sempre que o usuário não estiver digitando dentro de um campo de texto (TextField/TextArea)
        if (tabPanePrincipal != null) {
            tabPanePrincipal.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
                if (isDropdownInlineAberto()) {
                    return;
                }
                Node focusOwner = tabPanePrincipal.getScene() != null ? tabPanePrincipal.getScene().getFocusOwner() : null;
                if (focusOwner instanceof TextInputControl) {
                    return; // Não interceptar digitação nos campos de texto
                }

                if (!coresDoProduto.isEmpty() && corOpcoesLabels.size() > 1) {
                    if (event.getCode().isLetterKey() || (event.getText() != null && !event.getText().isEmpty() && Character.isLetter(event.getText().charAt(0)))) {
                        handleKeyNavigationCor(event);
                    }
                }
            });
        }
    }

    private void configurarSeletorSubcategorias() {
        if (chkPossuiSubcategorias != null) {
            chkPossuiSubcategorias.selectedProperty().addListener((obs, oldVal, newVal) -> {
                if (!isUpdatingProgrammatically) {
                    atualizarEstadoTravaQuantidade();
                }
            });
        }
    }

    public void handleKeyNavigationCor(KeyEvent event) {
        if (event == null || event.isAltDown() || event.isControlDown() || event.isMetaDown()) {
            return;
        }

        if (corOpcoesLabels.size() <= 1) return;

        int targetIndex = calcularProximoIndiceCor(corOpcoesLabels, indiceCorSelecionada, event.getText(), event.getCode(), System.currentTimeMillis());

        if (targetIndex != -1) {
            selecionarCorPorIndice(targetIndex);
            event.consume();
        }
    }

    public int calcularProximoIndiceCor(List<String> items, int currentIndex, String keyChar, KeyCode keyCode, long eventTime) {
        if (items == null || items.isEmpty()) return -1;

        if (keyChar == null || keyChar.isEmpty()) {
            if (keyCode != null && keyCode.isLetterKey()) {
                keyChar = keyCode.name().toLowerCase();
            }
        }

        if (keyChar == null || keyChar.isEmpty()) {
            if (keyCode == KeyCode.BACK_SPACE) {
                if (!typedPrefixCor.isEmpty()) {
                    typedPrefixCor = typedPrefixCor.substring(0, typedPrefixCor.length() - 1);
                    lastKeyCorTime = eventTime;
                }
            }
            return -1;
        }

        char ch = keyChar.charAt(0);
        if (!Character.isLetterOrDigit(ch) && ch != ' ') {
            return -1;
        }

        boolean sameKeyAgain = (eventTime - lastKeyCorTime < 1500) && typedPrefixCor.length() == 1 &&
                stripAccents(typedPrefixCor).equalsIgnoreCase(stripAccents(String.valueOf(ch)));

        if (eventTime - lastKeyCorTime > 1500) {
            typedPrefixCor = String.valueOf(ch);
        } else if (sameKeyAgain) {
            // Mantém tamanho 1 para continuar ciclando entre cores com a mesma letra inicial
        } else {
            typedPrefixCor += ch;
        }
        lastKeyCorTime = eventTime;

        int targetIndex = -1;

        if (sameKeyAgain || typedPrefixCor.length() == 1) {
            // Modo de ciclagem: busca a próxima cor estritamente após a posição atual, com wrap-around
            String searchChar = stripAccents(String.valueOf(ch)).toLowerCase();

            // 1. Busca estritamente após o índice atual
            for (int i = currentIndex + 1; i < items.size(); i++) {
                if (corItemMatches(items.get(i), searchChar)) {
                    targetIndex = i;
                    break;
                }
            }

            // 2. Se não encontrou após o atual, reinicia do início até o índice atual
            if (targetIndex == -1) {
                for (int i = 0; i <= currentIndex && i < items.size(); i++) {
                    if (corItemMatches(items.get(i), searchChar)) {
                        targetIndex = i;
                        break;
                    }
                }
            }
        } else {
            // Modo de digitação por prefixo multi-letras (ex: 'verm' -> Vermelho, 'verd' -> Verde)
            String searchPrefix = stripAccents(typedPrefixCor).toLowerCase().trim();
            for (int i = 0; i < items.size(); i++) {
                if (corItemMatches(items.get(i), searchPrefix)) {
                    targetIndex = i;
                    break;
                }
            }
        }

        return targetIndex;
    }

    public boolean corItemMatches(String itemText, String prefix) {
        if (itemText == null || prefix == null || prefix.isEmpty()) {
            return false;
        }
        String normalizedItem = stripAccents(itemText).toLowerCase().trim();
        String normalizedPrefix = stripAccents(prefix).toLowerCase().trim();

        if (normalizedItem.startsWith(normalizedPrefix)) {
            return true;
        }

        int dashIdx = normalizedItem.indexOf(" — ");
        if (dashIdx > 0) {
            String nameOnly = normalizedItem.substring(0, dashIdx).trim();
            if (nameOnly.startsWith(normalizedPrefix)) {
                return true;
            }
        }

        int parenIdx = normalizedItem.indexOf('(');
        if (parenIdx > 0) {
            String nameOnly = normalizedItem.substring(0, parenIdx).trim();
            if (nameOnly.startsWith(normalizedPrefix)) {
                return true;
            }
        }

        return false;
    }

    public static String stripAccents(String s) {
        if (s == null) return "";
        String normalized = Normalizer.normalize(s, Normalizer.Form.NFD);
        return normalized.replaceAll("\\p{M}", "");
    }

    private void configurarTabelaHistorico() {
        colDataHora.setCellValueFactory(cellData -> new SimpleStringProperty(cellData.getValue().getDataHoraFormatada()));
        colTipo.setCellValueFactory(cellData -> new SimpleStringProperty(cellData.getValue().getTipo()));
        colQtdAlterada.setCellValueFactory(cellData -> new SimpleStringProperty(cellData.getValue().getMovimentoFormatado()));
        colSaldo.setCellValueFactory(cellData -> new SimpleStringProperty(cellData.getValue().getSaldoFormatado()));
        colResponsavel.setCellValueFactory(cellData -> new SimpleStringProperty(cellData.getValue().getResponsavel()));
        colMotivo.setCellValueFactory(cellData -> new SimpleStringProperty(cellData.getValue().getMotivo() != null ? cellData.getValue().getMotivo() : "-"));

        // Badge estilizado para Tipo
        colTipo.setCellFactory(column -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setGraphic(null);
                    setText(null);
                } else {
                    Label badge = new Label(item.equalsIgnoreCase("ENTRADA") ? "ENTRADA" : (item.equalsIgnoreCase("SAIDA") ? "SAIDA" : "AJUSTE"));
                    badge.getStyleClass().add(item.equalsIgnoreCase("ENTRADA") ? "history-badge-in" : "history-badge-out");
                    HBox box = new HBox(badge);
                    box.setAlignment(Pos.CENTER);
                    setGraphic(box);
                    setText(null);
                }
            }
        });

        // Destaque colorido para a quantidade movimentada
        colQtdAlterada.setCellFactory(column -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setStyle("");
                } else {
                    setText(item);
                    if (item.startsWith("+")) {
                        setStyle("-fx-text-fill: #16A34A; -fx-font-weight: bold;");
                    } else if (item.startsWith("-")) {
                        setStyle("-fx-text-fill: #DC2626; -fx-font-weight: bold;");
                    } else {
                        setStyle("-fx-text-fill: #0F172A; -fx-font-weight: bold;");
                    }
                    setAlignment(Pos.CENTER);
                }
            }
        });

        // Responsável com destaque em negrito
        colResponsavel.setCellFactory(column -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                } else {
                    setText(item);
                    setStyle("-fx-font-weight: bold; -fx-text-fill: #1E293B;");
                    setAlignment(Pos.CENTER_LEFT);
                }
            }
        });

        tblHistorico.setItems(historicoList);

        com.swstock.database.DatabaseManager dbManager = (produtoDAO != null && produtoDAO.getDatabaseManager() != null)
                ? produtoDAO.getDatabaseManager()
                : com.swstock.database.DatabaseManager.getInstance();
        com.swstock.util.TablePreferencesHelper.vincular(tblHistorico, "produto_historico", dbManager);
    }

    private ProdutoSubcategoria resolverSubcategoriaDaCor(ProdutoCor cor) {
        if (cor == null) {
            return subcategoriaAtiva;
        }
        if (cor.getSubcategoriaId() != null) {
            for (ProdutoSubcategoria s : subcategoriasDoProduto) {
                if (java.util.Objects.equals(s.getId(), cor.getSubcategoriaId())) {
                    return s;
                }
            }
        }
        if (subcategoriasDoProduto.size() == 1) {
            return subcategoriasDoProduto.get(0);
        }
        return subcategoriaAtiva;
    }

    private String obterNomeSubcategoriaEfetiva(ProdutoCor cor) {
        if (cor != null && cor.getNomeSubcategoria() != null && !cor.getNomeSubcategoria().isBlank()) {
            return cor.getNomeSubcategoria().trim();
        }
        ProdutoSubcategoria sub = resolverSubcategoriaDaCor(cor);
        return sub != null ? sub.getNomeSubcategoria() : null;
    }

    private boolean corPertenceASubcategoria(ProdutoCor cor, ProdutoSubcategoria sub) {
        if (cor == null || sub == null) return false;
        if (cor.getSubcategoriaId() != null) {
            return java.util.Objects.equals(cor.getSubcategoriaId(), sub.getId());
        }
        return subcategoriasDoProduto.size() == 1;
    }

    private int calcularEstoqueTotalConsolidado() {
        if (!subcategoriasDoProduto.isEmpty()) {
            int somaSubs = subcategoriasDoProduto.stream().mapToInt(ProdutoSubcategoria::getQuantidade).sum();
            if (subcategoriasDoProduto.size() > 1) {
                int somaOrfas = todasCoresDoProduto.stream()
                        .filter(c -> c.getSubcategoriaId() == null)
                        .mapToInt(ProdutoCor::getQuantidade)
                        .sum();
                return somaSubs + somaOrfas;
            }
            return somaSubs;
        }
        if (!todasCoresDoProduto.isEmpty()) {
            return todasCoresDoProduto.stream().mapToInt(ProdutoCor::getQuantidade).sum();
        }
        return produto != null && produto.getQuantidade() != null ? produto.getQuantidade() : this.estoqueInicialProduto;
    }

    private void atualizarFeedbackDelta(int qtdAtual) {
        if (lblDeltaEstoque == null) return;
        int inicial = (corAtiva != null)
                ? estoqueInicialCor
                : ((subcategoriaAtiva != null && coresDoProduto.isEmpty()) ? estoqueInicialSubcategoria : estoqueInicialProduto);
        int diff = qtdAtual - inicial;
        lblDeltaEstoque.getStyleClass().removeAll("delta-pill-add", "delta-pill-remove", "delta-pill-neutral");
        lblDeltaEstoque.setStyle("");
        lblDeltaEstoque.setVisible(true);
        lblDeltaEstoque.setManaged(true);
        if (diff > 0) {
            lblDeltaEstoque.setText("+" + diff + (diff == 1 ? " item adicionado" : " itens adicionados"));
            lblDeltaEstoque.getStyleClass().add("delta-pill-add");
        } else if (diff < 0) {
            int abs = Math.abs(diff);
            lblDeltaEstoque.setText("-" + abs + (abs == 1 ? " item retirado" : " itens retirados"));
            lblDeltaEstoque.getStyleClass().add("delta-pill-remove");
        } else {
            lblDeltaEstoque.setText(produto == null || produto.getId() == null ? "Estoque inicial" : "Sem alteração");
            lblDeltaEstoque.getStyleClass().add("delta-pill-neutral");
        }
    }

    private void configurarCampoQuantidade() {
        txtQuantidade.textProperty().addListener((observable, oldValue, newValue) -> {
            if (isUpdatingProgrammatically) return;

            if (!newValue.matches("\\d*")) {
                txtQuantidade.setText(newValue.replaceAll("[^\\d]", ""));
                return;
            }

            if (!newValue.isEmpty()) {
                try {
                    int novaQtd = Integer.parseInt(newValue);
                    atualizarFeedbackDelta(novaQtd);
                    int inicial = (corAtiva != null)
                            ? estoqueInicialCor
                            : ((subcategoriaAtiva != null && coresDoProduto.isEmpty()) ? estoqueInicialSubcategoria : estoqueInicialProduto);
                    if (novaQtd != inicial) {
                        String varDesc = "";
                        String nomeSubCor = obterNomeSubcategoriaEfetiva(corAtiva);
                        if (corAtiva != null && nomeSubCor != null) {
                            varDesc = " (" + corAtiva.getNomeCor() + " - " + nomeSubCor + ")";
                        } else if (corAtiva != null) {
                            varDesc = " (" + corAtiva.getNomeCor() + ")";
                        } else if (subcategoriaAtiva != null) {
                            varDesc = " (" + subcategoriaAtiva.getNomeSubcategoria() + ")";
                        }
                        atualizarStatusPendente("Alteração pendente" + varDesc);
                    } else {
                        atualizarStatusSincronizado();
                    }
                } catch (NumberFormatException ignored) {}
            } else {
                atualizarFeedbackDelta(0);
            }
        });

        txtQuantidade.focusedProperty().addListener((obs, oldVal, hasFocus) -> {
            if (!hasFocus) {
                if (txtQuantidade.getText() == null || txtQuantidade.getText().trim().isEmpty()) {
                    setQuantidadeDisplay(0);
                    atualizarFeedbackDelta(0);
                }
            }
        });
    }

    public void setDialogStage(Stage stage) {
        this.stage = stage;
        if (this.stage != null) {
            this.stage.setOnCloseRequest(event -> {
                event.consume();
                handleFechar();
            });
        }
    }

    public void setProdutoDAO(ProdutoDAO produtoDAO) {
        this.produtoDAO = produtoDAO;
        if (produtoDAO != null && produtoDAO.getDatabaseManager() != null) {
            this.historicoEstoqueDAO = new HistoricoEstoqueDAO(produtoDAO.getDatabaseManager());
            this.produtoCorDAO = new ProdutoCorDAO(produtoDAO.getDatabaseManager());
            this.produtoSubcategoriaDAO = new ProdutoSubcategoriaDAO(produtoDAO.getDatabaseManager());
            this.funcionarioDAO = new FuncionarioDAO(produtoDAO.getDatabaseManager());
        } else {
            this.historicoEstoqueDAO = new HistoricoEstoqueDAO();
            this.produtoCorDAO = new ProdutoCorDAO();
            this.produtoSubcategoriaDAO = new ProdutoSubcategoriaDAO();
            this.funcionarioDAO = new FuncionarioDAO();
        }
    }

    public void setOnUpdateCallback(Runnable onUpdateCallback) {
        this.onUpdateCallback = onUpdateCallback;
    }

    public void setOnOpenMapCallback(java.util.function.Consumer<String> onOpenMapCallback) {
        this.onOpenMapCallback = onOpenMapCallback;
    }

    /**
     * Inicializa o modal com os dados do produto especificado.
     */
    public void setProduto(Produto produto) {
        this.produto = produto;
        this.corAtiva = null;
        this.subcategoriaAtiva = null;
        if (this.produtoDAO == null) {
            this.produtoDAO = new ProdutoDAO();
        }
        if (this.historicoEstoqueDAO == null) {
            this.historicoEstoqueDAO = new HistoricoEstoqueDAO();
        }
        if (this.produtoCorDAO == null) {
            this.produtoCorDAO = new ProdutoCorDAO(this.produtoDAO.getDatabaseManager());
        }
        if (this.produtoSubcategoriaDAO == null) {
            this.produtoSubcategoriaDAO = new ProdutoSubcategoriaDAO(this.produtoDAO.getDatabaseManager());
        }

        if (produto == null) {
            this.produto = new Produto();
            this.todasCoresDoProduto.clear();
            this.estoqueInicial = 0;
            this.estoqueInicialProduto = 0;
            this.estoqueInicialCor = 0;
            this.estoqueInicialSubcategoria = 0;
            lblModalNome.setText("Novo Produto");
            lblModalCodigo.setText("CÓDIGO: [Pendente de Cadastro]");
            setQuantidadeDisplay(0);
            if (lblEstoqueInicial != null) {
                lblEstoqueInicial.setText("0 un.");
            }
            atualizarStatusCriacao();
            txtPrecoVista.setText("0.00");
            txtPrecoPrazo.setText("0.00");
            txtCodigoLoja.setText("SKU-" + (int)(Math.random() * 900000 + 100000));
            if (txtGrupo != null) txtGrupo.setText("GERAL");
            if (txtSubcategoria != null) txtSubcategoria.setText("");
            if (chkPossuiSubcategorias != null) chkPossuiSubcategorias.setSelected(false);
            carregarHistorico();
            carregarSubcategoriasProduto(true);
            carregarCoresProduto();
            atualizarFeedbackDelta(0);
            carregarLimitesEstoqueProduto();
            carregarOperadoresRapidos();
        } else {
            if (produto.getId() != null) {
                try {
                    if (produtoCorDAO.hasCores(produto.getId()) || produtoSubcategoriaDAO.hasSubcategorias(produto.getId())) {
                        int totalSync = produtoCorDAO.sincronizarEstoquesSubcategoriasEProduto(produto.getId());
                        produto.setQuantidade(totalSync);
                    }
                } catch (SQLException e) {
                    LOGGER.log(Level.WARNING, "Aviso ao sincronizar saldos de cores e subcategorias ao abrir produto.", e);
                }
            }
            this.estoqueInicial = produto.getQuantidade() != null ? produto.getQuantidade() : 0;
            this.estoqueInicialProduto = this.estoqueInicial;
            this.estoqueInicialCor = 0;
            this.estoqueInicialSubcategoria = 0;
            lblModalNome.setText(produto.getNome() != null ? produto.getNome() : "Sem Nome");
            lblModalCodigo.setText("CÓDIGO: #" + (produto.getCodigoLoja() != null ? produto.getCodigoLoja() : "N/A"));
            setQuantidadeDisplay(this.estoqueInicial);
            if (lblEstoqueInicial != null) {
                lblEstoqueInicial.setText(this.estoqueInicial + " un.");
            }

            txtNome.setText(produto.getNome());
            txtCodigoLoja.setText(produto.getCodigoLoja());
            if (txtGrupo != null) {
                txtGrupo.setText(produto.getGrupo() != null ? produto.getGrupo() : "GERAL");
            }
            if (txtSubcategoria != null) {
                txtSubcategoria.setText(produto.getSubcategoria() != null ? produto.getSubcategoria() : "");
            }
            txtPrecoVista.setText(produto.getPrecoVista() != null ? String.format("%.2f", produto.getPrecoVista()) : "0.00");
            txtPrecoPrazo.setText(produto.getPrecoPrazo() != null ? String.format("%.2f", produto.getPrecoPrazo()) : "0.00");
            txtLocalizacao.setText(produto.getLocalizacao());
            txtUrlImagem.setText(produto.getUrlImagem());
            txtDescricaoBreve.setText(produto.getDescricaoBreve());

            fecharDropdownInline();
            atualizarStatusSincronizado();
            carregarHistorico();
            carregarSubcategoriasProduto(true);
            carregarCoresProduto();
            if (chkPossuiSubcategorias != null) {
                boolean possui = Boolean.TRUE.equals(produto.isTemSubcategorias()) || !subcategoriasDoProduto.isEmpty();
                isUpdatingProgrammatically = true;
                chkPossuiSubcategorias.setSelected(possui);
                isUpdatingProgrammatically = false;
            }
            atualizarEstadoTravaQuantidade();
            carregarLimitesEstoqueProduto();
            carregarOperadoresRapidos();
        }
    }

    public void carregarCoresProduto() {
        fecharDropdownInline();
        isUpdatingProgrammatically = true;
        todasCoresDoProduto.clear();
        coresDoProduto.clear();

        if (produto != null && produto.getId() != null) {
            try {
                List<ProdutoCor> coresBanco = produtoCorDAO.findByProdutoId(produto.getId());
                todasCoresDoProduto.addAll(coresBanco);
            } catch (SQLException e) {
                LOGGER.log(Level.SEVERE, "Erro ao buscar cores do produto.", e);
            }
        }

        if (subcategoriaAtiva != null) {
            for (ProdutoCor c : todasCoresDoProduto) {
                if (corPertenceASubcategoria(c, subcategoriaAtiva)) {
                    coresDoProduto.add(c);
                }
            }
        } else {
            coresDoProduto.addAll(todasCoresDoProduto);
        }

        List<String> items = new ArrayList<>();
        if (subcategoriaAtiva != null) {
            if (!coresDoProduto.isEmpty()) {
                int somaSub = coresDoProduto.stream().mapToInt(ProdutoCor::getQuantidade).sum();
                items.add("Todas de " + subcategoriaAtiva.getNomeSubcategoria() + " (" + somaSub + " un.)");
            } else {
                items.add("Nenhuma Cor em " + subcategoriaAtiva.getNomeSubcategoria());
            }
            for (ProdutoCor cor : coresDoProduto) {
                items.add(cor.getNomeCor() + " (" + cor.getQuantidade() + " un.)");
            }
        } else if (!subcategoriasDoProduto.isEmpty()) {
            if (!coresDoProduto.isEmpty()) {
                items.add("Todas as Cores (" + calcularEstoqueTotalConsolidado() + " un.)");
            } else {
                items.add("Nenhuma Cor (Estoque por Subcategoria)");
            }
            for (ProdutoCor cor : coresDoProduto) {
                String subRotulo = (cor.getNomeSubcategoria() != null && !cor.getNomeSubcategoria().isBlank())
                        ? cor.getNomeSubcategoria()
                        : (subcategoriasDoProduto.size() == 1 ? subcategoriasDoProduto.get(0).getNomeSubcategoria() : "Sem Subcat.");
                items.add(cor.getNomeCor() + " — " + subRotulo + " (" + cor.getQuantidade() + " un.)");
            }
        } else {
            items.add("Nenhuma Cor (Estoque Geral)");
            for (ProdutoCor cor : coresDoProduto) {
                items.add(cor.getNomeCor() + " (" + cor.getQuantidade() + " un.)");
            }
        }

        corOpcoesLabels.setAll(items);

        if (corAtiva != null) {
            int idx = -1;
            for (int i = 0; i < coresDoProduto.size(); i++) {
                if (java.util.Objects.equals(coresDoProduto.get(i).getId(), corAtiva.getId())) {
                    idx = i + 1;
                    corAtiva = coresDoProduto.get(i);
                    break;
                }
            }
            if (idx > 0) {
                indiceCorSelecionada = idx;
                atualizarTextoBotaoCor(corOpcoesLabels.get(idx));
                this.estoqueInicialCor = corAtiva.getQuantidade();
                setQuantidadeDisplay(corAtiva.getQuantidade());
                if (lblEstoqueInicial != null) lblEstoqueInicial.setText(corAtiva.getQuantidade() + " un.");
                atualizarFeedbackDelta(corAtiva.getQuantidade());
            } else {
                corAtiva = null;
                indiceCorSelecionada = 0;
                atualizarTextoBotaoCor(corOpcoesLabels.get(0));
                atualizarExibicaoSemCorSelecionada();
            }
        } else {
            indiceCorSelecionada = 0;
            atualizarTextoBotaoCor(corOpcoesLabels.get(0));
            atualizarExibicaoSemCorSelecionada();
        }
        isUpdatingProgrammatically = false;
        atualizarEstadoTravaQuantidade();
        carregarLimitesEstoqueProduto();
    }

    private void atualizarExibicaoSemCorSelecionada() {
        if (subcategoriaAtiva != null) {
            int qtdSub = !coresDoProduto.isEmpty()
                    ? coresDoProduto.stream().mapToInt(ProdutoCor::getQuantidade).sum()
                    : subcategoriaAtiva.getQuantidade();
            this.estoqueInicialSubcategoria = qtdSub;
            setQuantidadeDisplay(qtdSub);
            if (lblEstoqueInicial != null) lblEstoqueInicial.setText(qtdSub + " un.");
            atualizarFeedbackDelta(qtdSub);
        } else {
            int total = calcularEstoqueTotalConsolidado();
            this.estoqueInicialProduto = total;
            setQuantidadeDisplay(total);
            if (lblEstoqueInicial != null) lblEstoqueInicial.setText(total + " un.");
            atualizarFeedbackDelta(total);
        }
    }

    public void selecionarCorAtiva(ProdutoCor cor) {
        this.corAtiva = cor;
        if (cor != null) {
            this.estoqueInicialCor = cor.getQuantidade();
            String nomeSubCor = obterNomeSubcategoriaEfetiva(cor);
            if (nomeSubCor != null && txtSubcategoria != null) {
                txtSubcategoria.setText(nomeSubCor);
            }
            setQuantidadeDisplay(cor.getQuantidade());
            if (lblEstoqueInicial != null) lblEstoqueInicial.setText(cor.getQuantidade() + " un.");
            atualizarFeedbackDelta(cor.getQuantidade());
        } else {
            atualizarExibicaoSemCorSelecionada();
        }
        atualizarEstadoTravaQuantidade();
        carregarLimitesEstoqueProduto();
    }

    public void selecionarSubcategoriaAtiva(ProdutoSubcategoria sub) {
        this.subcategoriaAtiva = sub;
        if (sub != null) {
            if (txtSubcategoria != null) {
                txtSubcategoria.setText(sub.getNomeSubcategoria());
            }
            this.estoqueInicialSubcategoria = sub.getQuantidade();
            if (corAtiva != null && !corPertenceASubcategoria(corAtiva, sub)) {
                this.corAtiva = null;
            }
        }
        carregarCoresProduto();
    }

    public void carregarSubcategoriasProduto() {
        carregarSubcategoriasProduto(false);
    }

    private void carregarSubcategoriasProduto(boolean aberturaInicial) {
        fecharDropdownInline();
        isUpdatingProgrammatically = true;
        subcategoriasDoProduto.clear();

        if (produto != null && produto.getId() != null) {
            try {
                List<ProdutoSubcategoria> subs = produtoSubcategoriaDAO.findByProdutoId(produto.getId());
                subcategoriasDoProduto.addAll(subs);
            } catch (SQLException e) {
                LOGGER.log(Level.SEVERE, "Erro ao buscar subcategorias do produto.", e);
            }
        }

        List<String> items = new ArrayList<>();
        if (subcategoriasDoProduto.size() > 1) {
            int somaSubs = subcategoriasDoProduto.stream().mapToInt(ProdutoSubcategoria::getQuantidade).sum();
            items.add("Todas as Subcategorias (" + somaSubs + " un.)");
        } else {
            items.add("Nenhuma Subcategoria (Estoque Geral)");
        }
        for (ProdutoSubcategoria sub : subcategoriasDoProduto) {
            items.add(sub.getNomeSubcategoria() + " (" + sub.getQuantidade() + " un.)");
        }

        subcategoriaOpcoesLabels.setAll(items);

        if (chkPossuiSubcategorias != null && produto != null) {
            if (Boolean.TRUE.equals(produto.isTemSubcategorias()) || !subcategoriasDoProduto.isEmpty()) {
                chkPossuiSubcategorias.setSelected(true);
            }
        }

        // Quando o produto tem apenas 1 subcategoria, pré-seleciona automaticamente ao abrir;
        // quando tem múltiplas (> 1), inicia na visão geral consolidada ("Todas as Subcategorias")
        if (aberturaInicial && subcategoriaAtiva == null && subcategoriasDoProduto.size() == 1) {
            subcategoriaAtiva = subcategoriasDoProduto.get(0);
            if (produto != null) {
                produto.setSubcategoria(subcategoriaAtiva.getNomeSubcategoria());
                if (txtSubcategoria != null) {
                    txtSubcategoria.setText(subcategoriaAtiva.getNomeSubcategoria());
                }
            }
        }

        if (subcategoriaAtiva != null) {
            int idx = -1;
            for (int i = 0; i < subcategoriasDoProduto.size(); i++) {
                if (java.util.Objects.equals(subcategoriasDoProduto.get(i).getId(), subcategoriaAtiva.getId())) {
                    idx = i + 1;
                    subcategoriaAtiva = subcategoriasDoProduto.get(i);
                    break;
                }
            }
            if (idx > 0) {
                indiceSubcategoriaSelecionada = idx;
                atualizarTextoBotaoSubcategoria(subcategoriaOpcoesLabels.get(idx));
                this.estoqueInicialSubcategoria = subcategoriaAtiva.getQuantidade();
            } else {
                subcategoriaAtiva = null;
                indiceSubcategoriaSelecionada = 0;
                atualizarTextoBotaoSubcategoria(subcategoriaOpcoesLabels.get(0));
            }
        } else {
            indiceSubcategoriaSelecionada = 0;
            atualizarTextoBotaoSubcategoria(subcategoriaOpcoesLabels.get(0));
        }
        isUpdatingProgrammatically = false;
        atualizarEstadoTravaQuantidade();
        carregarLimitesEstoqueProduto();
    }

    /**
     * Trava para modificação de estoque:
     * - Se uma cor específica está selecionada (corAtiva != null): LIBERADO para editar a cor.
     * - Se uma subcategoria específica está selecionada:
     *     - Se essa subcategoria possui cores vinculadas: TRAVADO até selecionar uma cor dessa subcategoria.
     *     - Se essa subcategoria NÃO possui cores vinculadas: LIBERADO para editar a subcategoria diretamente.
     * - Se nenhuma subcategoria nem cor está selecionada e o produto possui cores ou subcategorias: TRAVADO.
     */
    private void atualizarEstadoTravaQuantidade() {
        boolean temCoresVisiveis = !coresDoProduto.isEmpty();
        boolean temQualquerCorNoProduto = !todasCoresDoProduto.isEmpty();
        boolean temSubcategorias = (chkPossuiSubcategorias != null) ? chkPossuiSubcategorias.isSelected() : !subcategoriasDoProduto.isEmpty();

        if (corAtiva != null) {
            if (txtQuantidade != null) txtQuantidade.setDisable(false);
            if (btnIncrement != null) btnIncrement.setDisable(false);
            if (btnDecrement != null) btnDecrement.setDisable(false);
            if (lblQuantidadeDesc != null) {
                String nomeSubCor = obterNomeSubcategoriaEfetiva(corAtiva);
                if (nomeSubCor != null) {
                    lblQuantidadeDesc.setText("ESTOQUE: " + corAtiva.getNomeCor() + " (" + nomeSubCor + ")");
                } else {
                    lblQuantidadeDesc.setText("ESTOQUE DA COR: " + corAtiva.getNomeCor());
                }
                lblQuantidadeDesc.setStyle("");
            }
        } else if (subcategoriaAtiva != null) {
            if (temCoresVisiveis) {
                if (txtQuantidade != null) txtQuantidade.setDisable(true);
                if (btnIncrement != null) btnIncrement.setDisable(true);
                if (btnDecrement != null) btnDecrement.setDisable(true);
                if (lblQuantidadeDesc != null) {
                    lblQuantidadeDesc.setText("ESTOQUE TOTAL " + subcategoriaAtiva.getNomeSubcategoria() + " (TRAVADO - SELECIONE UMA COR)");
                    lblQuantidadeDesc.setStyle("-fx-text-fill: #DC2626; -fx-font-weight: bold;");
                }
            } else {
                if (txtQuantidade != null) txtQuantidade.setDisable(false);
                if (btnIncrement != null) btnIncrement.setDisable(false);
                if (btnDecrement != null) btnDecrement.setDisable(false);
                if (lblQuantidadeDesc != null) {
                    lblQuantidadeDesc.setText("ESTOQUE DA SUBCATEGORIA: " + subcategoriaAtiva.getNomeSubcategoria());
                    lblQuantidadeDesc.setStyle("");
                }
            }
        } else if (temQualquerCorNoProduto || temSubcategorias) {
            if (txtQuantidade != null) txtQuantidade.setDisable(true);
            if (btnIncrement != null) btnIncrement.setDisable(true);
            if (btnDecrement != null) btnDecrement.setDisable(true);
            if (lblQuantidadeDesc != null) {
                if (temSubcategorias && temQualquerCorNoProduto) {
                    lblQuantidadeDesc.setText("ESTOQUE TOTAL (TRAVADO - SELECIONE SUBCATEGORIA OU COR)");
                } else if (temQualquerCorNoProduto) {
                    lblQuantidadeDesc.setText("ESTOQUE TOTAL (TRAVADO - SELECIONE UMA COR)");
                } else {
                    lblQuantidadeDesc.setText("ESTOQUE TOTAL (TRAVADO - PRODUTO COM SUBCATEGORIAS)");
                }
                lblQuantidadeDesc.setStyle("-fx-text-fill: #DC2626; -fx-font-weight: bold;");
            }
        } else {
            if (txtQuantidade != null) txtQuantidade.setDisable(false);
            if (btnIncrement != null) btnIncrement.setDisable(false);
            if (btnDecrement != null) btnDecrement.setDisable(false);
            if (lblQuantidadeDesc != null) {
                lblQuantidadeDesc.setText("UNIDADES EM ESTOQUE");
                lblQuantidadeDesc.setStyle("");
            }
        }
    }

    @FXML
    private void handleAbrirAdicionarCor() {
        if (produto == null || produto.getId() == null) {
            mostrarAlerta(Alert.AlertType.WARNING, "Salvar Primeiro", "Salve o cadastro básico do produto antes de adicionar cores.");
            return;
        }

        record NovaCorInput(String nomeCor, int qtdInicial, ProdutoSubcategoria subcategoria) {}

        Dialog<NovaCorInput> dialog = new Dialog<>();
        dialog.setTitle("Adicionar Cor");
        dialog.setHeaderText("Cadastrar nova cor para o produto:\n" + produto.getNome());
        if (stage != null) {
            dialog.initOwner(stage);
        } else if (tabPanePrincipal != null && tabPanePrincipal.getScene() != null) {
            dialog.initOwner(tabPanePrincipal.getScene().getWindow());
        }

        ButtonType btnOk = new ButtonType("Adicionar Cor", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(btnOk, ButtonType.CANCEL);

        VBox content = new VBox(10);
        content.setPadding(new javafx.geometry.Insets(14, 16, 14, 16));

        ComboBox<ProdutoSubcategoria> cbSubCor = null;
        if (!subcategoriasDoProduto.isEmpty()) {
            Label lblSub = new Label("Subcategoria da cor *:");
            lblSub.setStyle("-fx-font-weight: bold; -fx-font-size: 12px; -fx-text-fill: #6B21A8;");

            cbSubCor = new ComboBox<>(FXCollections.observableArrayList(subcategoriasDoProduto));
            cbSubCor.setPrefWidth(340);
            cbSubCor.setConverter(new javafx.util.StringConverter<>() {
                @Override
                public String toString(ProdutoSubcategoria s) {
                    return s != null ? s.getNomeSubcategoria() : "";
                }

                @Override
                public ProdutoSubcategoria fromString(String s) {
                    return null;
                }
            });
            ProdutoSubcategoria subInicial = null;
            if (subcategoriaAtiva != null) {
                subInicial = subcategoriasDoProduto.stream()
                        .filter(s -> java.util.Objects.equals(s.getId(), subcategoriaAtiva.getId()))
                        .findFirst()
                        .orElse(null);
            }
            if (subInicial == null && subcategoriasDoProduto.size() == 1) {
                subInicial = subcategoriasDoProduto.get(0);
            }
            cbSubCor.setValue(subInicial);
            content.getChildren().addAll(lblSub, cbSubCor);
        }

        Label lblNome = new Label("Nome da cor (ex: Azul, Vermelho, Preto Fosco) *:");
        lblNome.setStyle("-fx-font-weight: bold; -fx-font-size: 12px; -fx-text-fill: #1E293B;");
        TextField tfNome = new TextField();
        tfNome.setPrefWidth(340);
        tfNome.setPromptText("Digite o nome da cor...");
        com.swstock.util.DeadKeyHelper.attach(tfNome);

        Label lblQtd = new Label("Estoque inicial (opcional):");
        lblQtd.setStyle("-fx-font-weight: bold; -fx-font-size: 12px; -fx-text-fill: #1E293B;");
        TextField tfQtd = new TextField("0");
        tfQtd.setPrefWidth(120);
        tfQtd.textProperty().addListener((obs, o, n) -> {
            if (!n.matches("\\d*")) {
                tfQtd.setText(n.replaceAll("[^\\d]", ""));
            }
        });

        content.getChildren().addAll(lblNome, tfNome, lblQtd, tfQtd);
        dialog.getDialogPane().setContent(content);

        ComboBox<ProdutoSubcategoria> finalCbSubCor = cbSubCor;
        Node okButton = dialog.getDialogPane().lookupButton(btnOk);
        if (okButton != null) {
            Runnable atualizarBotaoOk = () -> okButton.setDisable(
                    tfNome.getText() == null || tfNome.getText().trim().isEmpty()
                            || (!subcategoriasDoProduto.isEmpty()
                                    && (finalCbSubCor == null || finalCbSubCor.getValue() == null)));
            atualizarBotaoOk.run();
            tfNome.textProperty().addListener((obs, o, n) -> atualizarBotaoOk.run());
            if (finalCbSubCor != null) {
                finalCbSubCor.valueProperty().addListener((obs, o, n) -> atualizarBotaoOk.run());
            }
        }

        Platform.runLater(tfNome::requestFocus);

        dialog.setResultConverter(bt -> {
            if (bt == btnOk) {
                String n = tfNome.getText() != null ? tfNome.getText().trim().toUpperCase() : "";
                if (n.isEmpty()) return null;
                int q = 0;
                try {
                    if (tfQtd.getText() != null && !tfQtd.getText().trim().isEmpty()) {
                        q = Integer.parseInt(tfQtd.getText().trim());
                    }
                } catch (NumberFormatException ignored) {}
                ProdutoSubcategoria subSel = finalCbSubCor != null ? finalCbSubCor.getValue() : null;
                return new NovaCorInput(n, Math.max(0, q), subSel);
            }
            return null;
        });

        Optional<NovaCorInput> result = dialog.showAndWait();
        if (result.isPresent()) {
            NovaCorInput input = result.get();
            String nomeCor = input.nomeCor();
            ProdutoSubcategoria subEscolhida = input.subcategoria();
            Integer subId = subEscolhida != null ? subEscolhida.getId() : null;
            String descCor = subEscolhida != null
                    ? (nomeCor + " (" + subEscolhida.getNomeSubcategoria() + ")")
                    : nomeCor;

            Optional<String> optResp = obterResponsavelAuxiliar(
                    "Responsável pelo Cadastro da Cor",
                    "Informe quem está cadastrando a cor '" + descCor + "':"
            );
            if (optResp.isEmpty()) {
                return;
            }
            String responsavel = optResp.get();

            try {
                boolean ok = produtoCorDAO.addCor(produto.getId(), subId, nomeCor, input.qtdInicial(), responsavel);
                if (ok) {
                    int novoTotal = produtoCorDAO.sincronizarEstoquesSubcategoriasEProduto(produto.getId());
                    produto.setQuantidade(novoTotal);
                    this.estoqueInicialProduto = novoTotal;
                    this.estoqueInicial = novoTotal;

                    if (subEscolhida != null) {
                        this.subcategoriaAtiva = subEscolhida;
                    }

                    List<ProdutoCor> cores = produtoCorDAO.findByProdutoId(produto.getId());
                    for (ProdutoCor c : cores) {
                        if (c.getNomeCor().equalsIgnoreCase(nomeCor) && java.util.Objects.equals(c.getSubcategoriaId(), subId)) {
                            this.corAtiva = c;
                            break;
                        }
                    }
                    carregarSubcategoriasProduto();
                    carregarCoresProduto();
                    carregarHistorico();
                    notificarAtualizacao();
                    mostrarAlerta(Alert.AlertType.INFORMATION, "Sucesso", "Cor '" + descCor + "' cadastrada com sucesso!");
                }
            } catch (SQLException e) {
                if (e.getMessage() != null && e.getMessage().contains("UNIQUE")) {
                    String msgDup = subEscolhida != null
                            ? "A cor '" + nomeCor + "' já está cadastrada na subcategoria '" + subEscolhida.getNomeSubcategoria() + "'."
                            : "Esta cor já está cadastrada para este produto.";
                    mostrarAlerta(Alert.AlertType.WARNING, "Cor Duplicada", msgDup);
                } else {
                    LOGGER.log(Level.SEVERE, "Erro ao adicionar cor.", e);
                    mostrarAlerta(Alert.AlertType.ERROR, "Erro", "Falha ao cadastrar cor: " + e.getMessage());
                }
            }
        }
    }

    @FXML
    private void handleAbrirGerenciarCores() {
        if (produto == null || produto.getId() == null) {
            mostrarAlerta(Alert.AlertType.WARNING, "Salvar Primeiro", "Salve o cadastro básico do produto antes de gerenciar cores.");
            return;
        }

        fecharDropdownInline();
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/swstock/view/ProductColorsModal.fxml"));
            Parent root = loader.load();

            ProductColorsController controller = loader.getController();
            Stage colorStage = new Stage();
            com.swstock.MainApp.applyAppIcon(colorStage);
            colorStage.setTitle("Cores do Produto: " + produto.getNome());
            colorStage.initModality(Modality.WINDOW_MODAL);
            colorStage.initOwner(tabPanePrincipal.getScene().getWindow());
            colorStage.setScene(new Scene(root));

            controller.setDialogStage(colorStage);
            controller.setProdutoCorDAO(produtoCorDAO);
            controller.setProdutoDAO(produtoDAO);
            controller.setProdutoSubcategoriaDAO(produtoSubcategoriaDAO);
            controller.setSubcategoriaInicial(subcategoriaAtiva);
            controller.setProduto(produto);
            if (responsavelEdicaoSelecionado != null && !responsavelEdicaoSelecionado.isBlank()) {
                controller.selecionarOperadorRapido(responsavelEdicaoSelecionado);
            }
            controller.configurarAtalhosTeclado(root);

            controller.setOnCorSelecionadaCallback(cor -> {
                this.corAtiva = cor;
                if (cor != null) {
                    if (cor.getSubcategoriaId() != null) {
                        for (ProdutoSubcategoria s : subcategoriasDoProduto) {
                            if (java.util.Objects.equals(s.getId(), cor.getSubcategoriaId())) {
                                this.subcategoriaAtiva = s;
                                break;
                            }
                        }
                    } else if (subcategoriasDoProduto.size() > 1) {
                        this.subcategoriaAtiva = null;
                    }
                }
            });

            controller.setOnModificacaoCallback(() -> {
                carregarSubcategoriasProduto();
                carregarCoresProduto();
                carregarHistorico();
                notificarAtualizacao();
            });

            colorStage.showAndWait();
            carregarSubcategoriasProduto();
            carregarCoresProduto();
            carregarHistorico();
            notificarAtualizacao();
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Erro ao abrir modal de cores.", e);
            mostrarAlerta(Alert.AlertType.ERROR, "Erro", "Não foi possível abrir o gerenciamento de cores: " + e.getMessage());
        }
    }

    @FXML
    private void handleAbrirAdicionarSubcategoria() {
        if (produto == null || produto.getId() == null) {
            mostrarAlerta(Alert.AlertType.WARNING, "Salvar Primeiro", "Salve o cadastro básico do produto antes de adicionar subcategorias.");
            return;
        }

        Dialog<String> dialog = new Dialog<>();
        dialog.setTitle("Adicionar Subcategoria");
        dialog.setHeaderText("Cadastrar / Associar subcategoria para:\n" + produto.getNome());
        if (stage != null) {
            dialog.initOwner(stage);
        } else if (tabPanePrincipal != null && tabPanePrincipal.getScene() != null) {
            dialog.initOwner(tabPanePrincipal.getScene().getWindow());
        }

        ButtonType btnOk = new ButtonType("Adicionar", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(btnOk, ButtonType.CANCEL);

        VBox content = new VBox(8);
        content.setPadding(new javafx.geometry.Insets(14, 14, 14, 14));

        Label lblInstrucao = new Label("Selecione uma subcategoria existente ou digite um novo nome:");
        lblInstrucao.setStyle("-fx-font-weight: bold; -fx-font-size: 12px; -fx-text-fill: #1E293B;");

        ComboBox<String> cbOpcoes = new ComboBox<>();
        cbOpcoes.setEditable(true);
        cbOpcoes.setPrefWidth(320);

        List<String> catalogo = produtoSubcategoriaDAO.getCatalogoSubcategorias();
        cbOpcoes.getItems().addAll(catalogo);

        if (cbOpcoes.getItems().isEmpty()) {
            cbOpcoes.setPromptText("Digite o nome (ex: 900ML, 3.6L, 18L, LINHA PRO)");
        } else {
            cbOpcoes.setPromptText("Selecione do catálogo ou digite nova...");
        }

        content.getChildren().addAll(lblInstrucao, cbOpcoes);
        dialog.getDialogPane().setContent(content);

        Platform.runLater(() -> {
            if (cbOpcoes.getEditor() != null) {
                cbOpcoes.getEditor().requestFocus();
            }
        });

        dialog.setResultConverter(dialogButton -> {
            if (dialogButton == btnOk) {
                String val = cbOpcoes.getEditor().getText();
                if (val == null || val.trim().isEmpty()) {
                    val = cbOpcoes.getValue();
                }
                return val != null ? val.trim().toUpperCase() : null;
            }
            return null;
        });

        Optional<String> result = dialog.showAndWait();
        if (result.isPresent() && !result.get().trim().isEmpty()) {
            String nomeSub = result.get().trim().toUpperCase();

            // Pede o responsável pela alteração (ou usa o já selecionado nos botões rápidos)
            Optional<String> optResp = obterResponsavelAuxiliar(
                    "Responsável pelo Cadastro da Subcategoria",
                    "Informe quem está cadastrando a subcategoria '" + nomeSub + "':"
            );
            if (optResp.isEmpty()) {
                return;
            }
            String responsavel = optResp.get();

            try {
                int qtdInicial = 0;
                if (subcategoriasDoProduto.isEmpty() && todasCoresDoProduto.isEmpty()
                        && produto != null && produto.getQuantidade() != null && produto.getQuantidade() > 0) {
                    qtdInicial = produto.getQuantidade();
                }

                boolean ok = produtoSubcategoriaDAO.addSubcategoria(produto.getId(), nomeSub, qtdInicial, responsavel);
                if (ok) {
                    if (chkPossuiSubcategorias != null) {
                        chkPossuiSubcategorias.setSelected(true);
                    }
                    produto.setTemSubcategorias(true);
                    produto.setSubcategoria(nomeSub);
                    if (txtSubcategoria != null) {
                        txtSubcategoria.setText(nomeSub);
                    }
                    int totalConsolidado = produtoCorDAO.sincronizarEstoquesSubcategoriasEProduto(produto.getId());
                    produto.setQuantidade(totalConsolidado);
                    this.estoqueInicialProduto = totalConsolidado;
                    this.estoqueInicial = totalConsolidado;
                    produtoDAO.updateSemHistorico(produto);

                    List<ProdutoSubcategoria> subs = produtoSubcategoriaDAO.findByProdutoId(produto.getId());
                    for (ProdutoSubcategoria s : subs) {
                        if (s.getNomeSubcategoria().equalsIgnoreCase(nomeSub)) {
                            this.subcategoriaAtiva = s;
                            break;
                        }
                    }
                    if (this.subcategoriaAtiva != null && this.corAtiva != null
                            && !corPertenceASubcategoria(this.corAtiva, this.subcategoriaAtiva)) {
                        this.corAtiva = null;
                    }
                    carregarSubcategoriasProduto();
                    carregarCoresProduto();
                    carregarHistorico();
                    notificarAtualizacao();
                    mostrarAlerta(Alert.AlertType.INFORMATION, "Sucesso", "Subcategoria '" + nomeSub + "' cadastrada e vinculada ao produto com sucesso!");
                }
            } catch (SQLException e) {
                if (e.getMessage() != null && e.getMessage().contains("UNIQUE")) {
                    mostrarAlerta(Alert.AlertType.WARNING, "Subcategoria Duplicada", "Esta subcategoria já está cadastrada para este produto.");
                } else {
                    LOGGER.log(Level.SEVERE, "Erro ao adicionar subcategoria.", e);
                    mostrarAlerta(Alert.AlertType.ERROR, "Erro", "Falha ao cadastrar subcategoria: " + e.getMessage());
                }
            }
        }
    }

    @FXML
    private void handleAbrirGerenciarSubcategorias() {
        if (produto == null || produto.getId() == null) {
            mostrarAlerta(Alert.AlertType.WARNING, "Salvar Primeiro", "Salve o cadastro básico do produto antes de gerenciar subcategorias.");
            return;
        }

        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/swstock/view/ProductSubcategoriesModal.fxml"));
            Parent root = loader.load();

            ProductSubcategoriesController controller = loader.getController();
            Stage subStage = new Stage();
            com.swstock.MainApp.applyAppIcon(subStage);
            subStage.setTitle("Gerenciar Subcategorias - " + produto.getNome());
            subStage.initModality(Modality.WINDOW_MODAL);
            subStage.initOwner(tabPanePrincipal.getScene().getWindow());
            subStage.setScene(new Scene(root));
            subStage.setResizable(false);

            controller.setDialogStage(subStage);
            controller.setProdutoSubcategoriaDAO(produtoSubcategoriaDAO);
            controller.setProdutoCorDAO(produtoCorDAO);
            controller.setProdutoDAO(produtoDAO);
            controller.setProduto(produto);
            if (responsavelEdicaoSelecionado != null && !responsavelEdicaoSelecionado.isBlank()) {
                controller.selecionarOperadorRapido(responsavelEdicaoSelecionado);
            }

            controller.setOnSubcategoriaSelecionadaCallback(sub -> {
                this.subcategoriaAtiva = sub;
                selecionarSubcategoriaAtiva(sub);
            });

            controller.setOnModificacaoCallback(() -> {
                carregarSubcategoriasProduto();
                carregarCoresProduto();
                carregarHistorico();
                notificarAtualizacao();
            });

            subStage.showAndWait();
            carregarSubcategoriasProduto();
            carregarCoresProduto();
            carregarHistorico();
            notificarAtualizacao();
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Erro ao abrir modal de subcategorias.", e);
            mostrarAlerta(Alert.AlertType.ERROR, "Erro", "Não foi possível abrir o gerenciamento de subcategorias: " + e.getMessage());
        }
    }

    /**
     * Carrega os registros de movimentação de estoque e atualiza os cartões de métricas.
     */
    public void carregarHistorico() {
        if (produto == null || produto.getId() == null) {
            historicoList.clear();
            if (lblTotalAdicionado != null) lblTotalAdicionado.setText("+0 un.");
            if (lblTotalSubtraido != null) lblTotalSubtraido.setText("-0 un.");
            if (lblSaldoAtualHistorico != null) lblSaldoAtualHistorico.setText("0 un.");
            if (lblFiltroHistoricoStatus != null) lblFiltroHistoricoStatus.setText("Produto não cadastrado ainda.");
            return;
        }

        try {
            LocalDate dataFiltro = dpFiltroData != null ? dpFiltroData.getValue() : null;
            List<HistoricoEstoque> lista;

            if (dataFiltro != null) {
                lista = historicoEstoqueDAO.findByProdutoAndDate(produto.getId(), dataFiltro);
                if (lblFiltroHistoricoStatus != null) {
                    lblFiltroHistoricoStatus.setText("Exibindo: " + dataFiltro.format(DATE_DISPLAY_FORMATTER) + " (" + lista.size() + " movimentos)");
                }
            } else {
                lista = historicoEstoqueDAO.findByProduto(produto.getId());
                if (lblFiltroHistoricoStatus != null) {
                    lblFiltroHistoricoStatus.setText("Exibindo: Todos os Registros (" + lista.size() + " movimentos)");
                }
            }

            historicoList.setAll(lista);

            int totalAdd = historicoEstoqueDAO.getTotalAdicionado(produto.getId());
            int totalSub = historicoEstoqueDAO.getTotalSubtraido(produto.getId());
            int saldo = produto.getQuantidade() != null ? produto.getQuantidade() : 0;

            if (lblTotalAdicionado != null) lblTotalAdicionado.setText("+" + totalAdd + " un.");
            if (lblTotalSubtraido != null) lblTotalSubtraido.setText("-" + totalSub + " un.");
            if (lblSaldoAtualHistorico != null) lblSaldoAtualHistorico.setText(saldo + " un.");

        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "Erro ao carregar histórico de movimentações de estoque.", e);
        }
    }

    @FXML
    private void handleFiltrarData() {
        carregarHistorico();
    }

    @FXML
    private void handleFiltrarHoje() {
        if (dpFiltroData != null) {
            dpFiltroData.setValue(LocalDate.now());
        }
        carregarHistorico();
    }

    @FXML
    private void handleLimparFiltroData() {
        if (dpFiltroData != null) {
            dpFiltroData.setValue(null);
        }
        carregarHistorico();
    }

    @FXML
    private void handleVerLocalMapa() {
        String loc = txtLocalizacao.getText();
        if (loc == null || loc.trim().isEmpty()) {
            mostrarAlerta(Alert.AlertType.INFORMATION, "Localização Não Cadastrada",
                    "Este produto ainda não possui localização definida.\nDigite uma estante (ex: 'Estante A1') para visualizá-la no mapa.");
            txtLocalizacao.requestFocus();
            return;
        }

        if (onOpenMapCallback != null) {
            onOpenMapCallback.accept(loc.trim());
        }
    }

    private void setQuantidadeDisplay(int qtd) {
        isUpdatingProgrammatically = true;
        txtQuantidade.setText(String.valueOf(qtd));
        isUpdatingProgrammatically = false;
    }

    @FXML
    private void handleBuscarNaWeb() {
        String termo = txtNome.getText();
        if (termo == null || termo.trim().isEmpty()) {
            mostrarAlerta(Alert.AlertType.WARNING, "Aviso", "Digite o nome do produto antes de buscar na internet.");
            txtNome.requestFocus();
            return;
        }

        exibirLoadingWeb(true, "Buscando fotos e dados na internet para: '" + termo.trim() + "'...");

        CompletableFuture.supplyAsync(() -> enrichmentService.buscarEEnriquecer(termo))
                .thenAccept(resultado -> Platform.runLater(() -> {
                    exibirLoadingWeb(false, "");

                    if (!resultado.success()) {
                        mostrarAlerta(Alert.AlertType.WARNING, "Busca Web",
                                "Não foi possível localizar dados na internet para este termo.\n" + resultado.statusMessage());
                        return;
                    }

                    if (resultado.generatedDescription() != null && !resultado.generatedDescription().isEmpty()) {
                        txtDescricaoBreve.setText(resultado.generatedDescription());
                    }

                    imagensEncontradas = resultado.candidateImageUrls();
                    if (!imagensEncontradas.isEmpty()) {
                        indiceImagemAtual = 0;
                        txtUrlImagem.setText(imagensEncontradas.get(0));
                        carregarImagem(imagensEncontradas.get(0));

                        if (imagensEncontradas.size() > 1) {
                            boxImageNav.setVisible(true);
                            boxImageNav.setManaged(true);
                            atualizarContadorFotos();
                        } else {
                            boxImageNav.setVisible(false);
                            boxImageNav.setManaged(false);
                        }
                    } else {
                        boxImageNav.setVisible(false);
                        boxImageNav.setManaged(false);
                    }

                    atualizarStatusOk("Dados preenchidos pela busca web");
                }))
                .exceptionally(ex -> {
                    Platform.runLater(() -> {
                        exibirLoadingWeb(false, "");
                        LOGGER.log(Level.SEVERE, "Erro inesperado na busca web.", ex);
                        mostrarAlerta(Alert.AlertType.ERROR, "Erro", "Erro ao executar busca na web: " + ex.getMessage());
                    });
                    return null;
                });
    }

    @FXML
    private void handleFotoAnterior() {
        if (imagensEncontradas != null && !imagensEncontradas.isEmpty()) {
            indiceImagemAtual--;
            if (indiceImagemAtual < 0) {
                indiceImagemAtual = imagensEncontradas.size() - 1;
            }
            String url = imagensEncontradas.get(indiceImagemAtual);
            txtUrlImagem.setText(url);
            carregarImagem(url);
            atualizarContadorFotos();
        }
    }

    @FXML
    private void handleFotoProxima() {
        if (imagensEncontradas != null && !imagensEncontradas.isEmpty()) {
            indiceImagemAtual++;
            if (indiceImagemAtual >= imagensEncontradas.size()) {
                indiceImagemAtual = 0;
            }
            String url = imagensEncontradas.get(indiceImagemAtual);
            txtUrlImagem.setText(url);
            carregarImagem(url);
            atualizarContadorFotos();
        }
    }

    private void atualizarContadorFotos() {
        lblFotoCounter.setText((indiceImagemAtual + 1) + " / " + imagensEncontradas.size());
    }

    private void exibirLoadingWeb(boolean exibindo, String mensagem) {
        boxLoadingWeb.setVisible(exibindo);
        boxLoadingWeb.setManaged(exibindo);
        lblLoadingWebText.setText(mensagem);
        if (btnBuscarWebNome != null) {
            btnBuscarWebNome.setDisable(exibindo);
        }
    }

    @FXML
    private void handleIncrement() {
        if (!coresDoProduto.isEmpty() && corAtiva == null) {
            mostrarAlerta(Alert.AlertType.WARNING, "Seleção Necessária",
                    "Selecione uma cor no menu para alterar a quantidade.");
            return;
        }
        if (!subcategoriasDoProduto.isEmpty() && subcategoriaAtiva == null && corAtiva == null) {
            mostrarAlerta(Alert.AlertType.WARNING, "Seleção Necessária",
                    "Este produto possui controle por subcategorias.\nSelecione uma subcategoria ou cor específica para alterar a quantidade.");
            return;
        }
        int atual = parseQuantidadeAtual();
        int novo = atual + 1;
        setQuantidadeDisplay(novo);
        atualizarFeedbackDelta(novo);
        String nomeSubCor = obterNomeSubcategoriaEfetiva(corAtiva);
        if (corAtiva != null && nomeSubCor != null) {
            atualizarStatusPendente("Alteração pendente (" + corAtiva.getNomeCor() + " - " + nomeSubCor + ")");
        } else if (corAtiva != null) {
            atualizarStatusPendente("Alteração pendente (" + corAtiva.getNomeCor() + ")");
        } else if (subcategoriaAtiva != null) {
            atualizarStatusPendente("Alteração pendente (" + subcategoriaAtiva.getNomeSubcategoria() + ")");
        } else if (todasCoresDoProduto.isEmpty() && subcategoriasDoProduto.isEmpty()) {
            atualizarStatusPendente("Alteração pendente");
        }
    }

    @FXML
    private void handleDecrement() {
        if (!coresDoProduto.isEmpty() && corAtiva == null) {
            mostrarAlerta(Alert.AlertType.WARNING, "Seleção Necessária",
                    "Selecione uma cor no menu para alterar a quantidade.");
            return;
        }
        if (!subcategoriasDoProduto.isEmpty() && subcategoriaAtiva == null && corAtiva == null) {
            mostrarAlerta(Alert.AlertType.WARNING, "Seleção Necessária",
                    "Este produto possui controle por subcategorias.\nSelecione uma subcategoria ou cor específica para alterar a quantidade.");
            return;
        }
        int atual = parseQuantidadeAtual();
        if (atual > 0) {
            int novo = atual - 1;
            setQuantidadeDisplay(novo);
            atualizarFeedbackDelta(novo);
            String nomeSubCor = obterNomeSubcategoriaEfetiva(corAtiva);
            if (corAtiva != null && nomeSubCor != null) {
                atualizarStatusPendente("Alteração pendente (" + corAtiva.getNomeCor() + " - " + nomeSubCor + ")");
            } else if (corAtiva != null) {
                atualizarStatusPendente("Alteração pendente (" + corAtiva.getNomeCor() + ")");
            } else if (subcategoriaAtiva != null) {
                atualizarStatusPendente("Alteração pendente (" + subcategoriaAtiva.getNomeSubcategoria() + ")");
            } else if (todasCoresDoProduto.isEmpty() && subcategoriasDoProduto.isEmpty()) {
                atualizarStatusPendente("Alteração pendente");
            }
        }
    }

    private int parseQuantidadeAtual() {
        try {
            String txt = txtQuantidade.getText();
            return (txt == null || txt.trim().isEmpty()) ? 0 : Integer.parseInt(txt.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void atualizarStatusSincronizado() {
        atualizarStatusOk("Sincronizado com SQLite");
    }

    private void atualizarStatusOk(String texto) {
        if (lblAutoSaveStatus == null) return;
        lblAutoSaveStatus.setStyle("");
        lblAutoSaveStatus.getStyleClass().removeAll("product-status-pill-ok", "product-status-pill-pending", "product-status-pill-create");
        lblAutoSaveStatus.getStyleClass().add("product-status-pill-ok");
        lblAutoSaveStatus.setText(texto);
    }

    private void atualizarStatusPendente(String texto) {
        if (lblAutoSaveStatus == null) return;
        lblAutoSaveStatus.setStyle("");
        lblAutoSaveStatus.getStyleClass().removeAll("product-status-pill-ok", "product-status-pill-pending", "product-status-pill-create");
        lblAutoSaveStatus.getStyleClass().add("product-status-pill-pending");
        lblAutoSaveStatus.setText(texto);
    }

    private void atualizarStatusCriacao() {
        if (lblAutoSaveStatus == null) return;
        lblAutoSaveStatus.setStyle("");
        lblAutoSaveStatus.getStyleClass().removeAll("product-status-pill-ok", "product-status-pill-pending", "product-status-pill-create");
        lblAutoSaveStatus.getStyleClass().add("product-status-pill-create");
        lblAutoSaveStatus.setText("Modo Criação");
    }

    @FXML
    private void handleSalvarAlteracoes() {
        // TRAVA OBRIGATÓRIA: não permite salvar enquanto nenhum responsável tiver sido selecionado
        if (responsavelEdicaoSelecionado == null || responsavelEdicaoSelecionado.isBlank()) {
            atualizarEstadoBotaoSalvar();
            mostrarAlerta(Alert.AlertType.WARNING, "Responsável Obrigatório",
                    "Selecione quem realizou a alteração nos botões rápidos antes de salvar.");
            return;
        }

        if (!validarFormulario()) {
            return;
        }

        String responsavel = responsavelEdicaoSelecionado.trim();

        int qtdFinal = parseQuantidadeAtual();

        // Se estiver editando uma cor específica
        if (corAtiva != null) {
            try {
                produtoCorDAO.updateQuantidade(corAtiva.getId(), qtdFinal, null, responsavel);
                corAtiva.setQuantidade(qtdFinal);
                this.estoqueInicialCor = qtdFinal;

                // Sincroniza todas as subcategorias com cores vinculadas e recalcula o total real do produto
                int totalQtd = produtoCorDAO.sincronizarEstoquesSubcategoriasEProduto(produto.getId());
                produto.setQuantidade(totalQtd);
                this.estoqueInicialProduto = totalQtd;
                this.estoqueInicial = totalQtd;

                String nomeSubEfetiva = obterNomeSubcategoriaEfetiva(corAtiva);

                produto.setNome(txtNome.getText().trim());
                produto.setCodigoLoja(txtCodigoLoja.getText().trim());
                if (txtGrupo != null) {
                    produto.setGrupo(txtGrupo.getText() != null && !txtGrupo.getText().trim().isEmpty() ? txtGrupo.getText().trim() : "GERAL");
                }
                if (nomeSubEfetiva != null) {
                    produto.setSubcategoria(nomeSubEfetiva);
                    if (txtSubcategoria != null) {
                        txtSubcategoria.setText(nomeSubEfetiva);
                    }
                } else if (txtSubcategoria != null) {
                    produto.setSubcategoria(txtSubcategoria.getText().trim());
                }
                produto.setPrecoVista(Double.parseDouble(txtPrecoVista.getText().trim().replace(",", ".")));
                produto.setPrecoPrazo(Double.parseDouble(txtPrecoPrazo.getText().trim().replace(",", ".")));
                produto.setLocalizacao(txtLocalizacao.getText().trim());
                produto.setUrlImagem(txtUrlImagem.getText().trim());
                produto.setDescricaoBreve(txtDescricaoBreve.getText().trim());
                produto.setTemSubcategorias((chkPossuiSubcategorias != null && chkPossuiSubcategorias.isSelected()) || !subcategoriasDoProduto.isEmpty());
                aplicarLimitesEstoqueNaCorAtiva();

                produtoDAO.updateSemHistorico(produto);
                String msgSucesso = "Estoque da cor '" + corAtiva.getNomeCor() + "'" +
                        (nomeSubEfetiva != null ? " (" + nomeSubEfetiva + ")" : "") +
                        " e dados salvos no SQLite!";
                mostrarAlerta(Alert.AlertType.INFORMATION, "Sucesso", msgSucesso);

                atualizarStatusSincronizado();
                carregarSubcategoriasProduto();
                carregarCoresProduto();
                carregarHistorico();
                notificarAtualizacao();
                fecharModal();
            } catch (SQLException e) {
                LOGGER.log(Level.SEVERE, "Erro ao salvar alteração da cor.", e);
                mostrarAlerta(Alert.AlertType.ERROR, "Erro", "Falha ao salvar cor: " + e.getMessage());
            }
            return;
        }

        // Se estiver editando uma subcategoria específica que NÃO possui cores vinculadas a ela
        if (subcategoriaAtiva != null && coresDoProduto.isEmpty()) {
            try {
                produtoSubcategoriaDAO.updateQuantidade(subcategoriaAtiva.getId(), qtdFinal, "Modificação de estoque [" + subcategoriaAtiva.getNomeSubcategoria() + "]", responsavel);
                subcategoriaAtiva.setQuantidade(qtdFinal);
                this.estoqueInicialSubcategoria = qtdFinal;

                // Recalcula total consolidado do produto (somando subcategorias diretas + subcategorias com cores)
                int totalQtd = produtoCorDAO.sincronizarEstoquesSubcategoriasEProduto(produto.getId());
                produto.setQuantidade(totalQtd);
                this.estoqueInicialProduto = totalQtd;
                this.estoqueInicial = totalQtd;

                produto.setNome(txtNome.getText().trim());
                produto.setCodigoLoja(txtCodigoLoja.getText().trim());
                if (txtGrupo != null) {
                    produto.setGrupo(txtGrupo.getText() != null && !txtGrupo.getText().trim().isEmpty() ? txtGrupo.getText().trim() : "GERAL");
                }
                produto.setSubcategoria(subcategoriaAtiva.getNomeSubcategoria());
                if (txtSubcategoria != null) {
                    txtSubcategoria.setText(subcategoriaAtiva.getNomeSubcategoria());
                }
                produto.setPrecoVista(Double.parseDouble(txtPrecoVista.getText().trim().replace(",", ".")));
                produto.setPrecoPrazo(Double.parseDouble(txtPrecoPrazo.getText().trim().replace(",", ".")));
                produto.setLocalizacao(txtLocalizacao.getText().trim());
                produto.setUrlImagem(txtUrlImagem.getText().trim());
                produto.setDescricaoBreve(txtDescricaoBreve.getText().trim());
                produto.setTemSubcategorias(true);
                aplicarLimitesEstoqueNoProduto();

                produtoDAO.updateSemHistorico(produto);
                mostrarAlerta(Alert.AlertType.INFORMATION, "Sucesso", "Estoque da subcategoria '" + subcategoriaAtiva.getNomeSubcategoria() + "' e dados salvos no SQLite!");

                atualizarStatusSincronizado();
                carregarSubcategoriasProduto();
                carregarCoresProduto();
                carregarHistorico();
                notificarAtualizacao();
                fecharModal();
            } catch (SQLException e) {
                LOGGER.log(Level.SEVERE, "Erro ao salvar alteração da subcategoria.", e);
                mostrarAlerta(Alert.AlertType.ERROR, "Erro", "Falha ao salvar subcategoria: " + e.getMessage());
            }
            return;
        }

        // Caso padrão (Estoque Geral ou salvando apenas dados cadastrais de produto com variações)
        produto.setNome(txtNome.getText().trim());
        produto.setCodigoLoja(txtCodigoLoja.getText().trim());
        if (txtGrupo != null) {
            produto.setGrupo(txtGrupo.getText() != null && !txtGrupo.getText().trim().isEmpty() ? txtGrupo.getText().trim() : "GERAL");
        }
        if (txtSubcategoria != null) {
            produto.setSubcategoria(txtSubcategoria.getText().trim());
        }
        produto.setPrecoVista(Double.parseDouble(txtPrecoVista.getText().trim().replace(",", ".")));
        produto.setPrecoPrazo(Double.parseDouble(txtPrecoPrazo.getText().trim().replace(",", ".")));
        produto.setLocalizacao(txtLocalizacao.getText().trim());

        // Se o produto possui cores ou subcategorias mas nenhuma variação específica está selecionada, preserva o estoque consolidado
        if (produto.getId() != null && (!todasCoresDoProduto.isEmpty() || !subcategoriasDoProduto.isEmpty()) && corAtiva == null) {
            try {
                int totalConsolidado = produtoCorDAO.sincronizarEstoquesSubcategoriasEProduto(produto.getId());
                produto.setQuantidade(totalConsolidado);
                qtdFinal = totalConsolidado;
            } catch (SQLException ignored) {}
        } else {
            produto.setQuantidade(qtdFinal);
        }
        produto.setUrlImagem(txtUrlImagem.getText().trim());
        produto.setDescricaoBreve(txtDescricaoBreve.getText().trim());
        produto.setTemSubcategorias((chkPossuiSubcategorias != null && chkPossuiSubcategorias.isSelected()) || !subcategoriasDoProduto.isEmpty());
        aplicarLimitesEstoqueNoProduto();

        try {
            if (produto.getId() == null) {
                produtoDAO.upsert(produto);
                if (produto.getId() != null) {
                    HistoricoEstoque h = new HistoricoEstoque(
                            produto.getId(),
                            qtdFinal > 0 ? "ENTRADA" : "AJUSTE",
                            qtdFinal,
                            0,
                            qtdFinal,
                            "Modificação de estoque",
                            responsavel
                    );
                    historicoEstoqueDAO.insert(h);
                }
                mostrarAlerta(Alert.AlertType.INFORMATION, "Sucesso", "Produto cadastrado com sucesso!");
            } else {
                if ((!todasCoresDoProduto.isEmpty() && corAtiva == null) || (!subcategoriasDoProduto.isEmpty() && subcategoriaAtiva == null)) {
                    produtoDAO.updateSemHistorico(produto);
                } else {
                    produtoDAO.update(produto, responsavel, "Modificação de estoque");
                }
                this.estoqueInicial = qtdFinal;
                this.estoqueInicialProduto = qtdFinal;
                atualizarFeedbackDelta(qtdFinal);
                mostrarAlerta(Alert.AlertType.INFORMATION, "Sucesso", "Alterações salvas no SQLite!");
            }
            atualizarStatusSincronizado();
            carregarSubcategoriasProduto();
            carregarCoresProduto();
            carregarHistorico();
            notificarAtualizacao();
            fecharModal();
        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "Erro ao salvar produto.", e);
            mostrarAlerta(Alert.AlertType.ERROR, "Erro de Banco de Dados",
                    "Falha ao persistir alterações: " + e.getMessage());
        }
    }

    @FXML
    private void handleExcluirProduto() {
        if (produto.getId() == null) {
            fecharModal();
            return;
        }

        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.setTitle("Confirmar Exclusão");
        confirm.setHeaderText("Excluir o produto '" + produto.getNome() + "'?");
        confirm.setContentText("Esta ação é irreversível e removerá o item e suas cores do banco SQLite.");

        Optional<ButtonType> result = confirm.showAndWait();
        if (result.isPresent() && result.get() == ButtonType.OK) {
            Optional<String> optResp = obterResponsavelAuxiliar(
                    "Responsável pela Exclusão",
                    "Informe quem está excluindo o produto '" + produto.getNome() + "':"
            );
            if (optResp.isEmpty()) {
                return;
            }

            try {
                produtoDAO.delete(produto.getId());
                notificarAtualizacao();
                fecharModal();
            } catch (SQLException e) {
                LOGGER.log(Level.SEVERE, "Erro ao excluir produto.", e);
                mostrarAlerta(Alert.AlertType.ERROR, "Erro", "Falha ao excluir produto: " + e.getMessage());
            }
        }
    }

    @FXML
    private void handleFechar() {
        fecharDropdownInline();
        if (produto != null) {
            produto.setQuantidade(this.estoqueInicialProduto);
        }
        if (corAtiva != null) {
            corAtiva.setQuantidade(this.estoqueInicialCor);
        }
        fecharModal();
    }

    private void fecharModal() {
        if (stage != null) {
            stage.close();
        }
    }

    private void notificarAtualizacao() {
        if (onUpdateCallback != null) {
            onUpdateCallback.run();
        }
    }

    private boolean validarFormulario() {
        if (txtNome.getText() == null || txtNome.getText().trim().isEmpty()) {
            mostrarAlerta(Alert.AlertType.WARNING, "Validação", "O Nome do produto é obrigatório.");
            return false;
        }
        if (txtCodigoLoja.getText() == null || txtCodigoLoja.getText().trim().isEmpty()) {
            mostrarAlerta(Alert.AlertType.WARNING, "Validação", "O Código da Loja (SKU) é obrigatório.");
            return false;
        }
        try {
            Double.parseDouble(txtPrecoVista.getText().trim().replace(",", "."));
        } catch (Exception e) {
            mostrarAlerta(Alert.AlertType.WARNING, "Validação", "Preço a Vista inválido.");
            return false;
        }
        try {
            Double.parseDouble(txtPrecoPrazo.getText().trim().replace(",", "."));
        } catch (Exception e) {
            mostrarAlerta(Alert.AlertType.WARNING, "Validação", "Preço a Prazo inválido.");
            return false;
        }
        if (chkLimitesPersonalizados != null && chkLimitesPersonalizados.isSelected()) {
            try {
                int r = parseLimiteCampo(txtLimiteRuim, -1);
                int b = parseLimiteCampo(txtLimiteBaixo, -1);
                int bom = parseLimiteCampo(txtLimiteBom, -1);
                if (txtLimiteRuim == null || txtLimiteRuim.getText().trim().isEmpty()
                        || txtLimiteBaixo == null || txtLimiteBaixo.getText().trim().isEmpty()
                        || txtLimiteBom == null || txtLimiteBom.getText().trim().isEmpty()
                        || r < 0 || b < r || bom <= b) {
                    mostrarAlerta(Alert.AlertType.WARNING, "Validação",
                            "Limites de estoque inválidos.\nO nível Baixo (Laranja) deve ser maior ou igual ao Ruim (Vermelho) e o nível Bom (Verde) deve ser maior que o Baixo (Laranja).");
                    return false;
                }
            } catch (Exception e) {
                mostrarAlerta(Alert.AlertType.WARNING, "Validação", "Limites de cores de estoque inválidos.");
                return false;
            }
        }
        return true;
    }

    private void carregarImagem(String url) {
        if (url != null && !url.trim().isEmpty()) {
            String urlLimpa = url.trim();
            try {
                Image image = new Image(urlLimpa, true);
                image.errorProperty().addListener((obs, oldV, hasError) -> {
                    if (hasError) {
                        baixarImagemComHttpClient(urlLimpa);
                    }
                });
                image.progressProperty().addListener((obs, oldV, progress) -> {
                    if (progress.doubleValue() >= 1.0 && !image.isError()) {
                        lblFotoPlaceholder.setVisible(false);
                        lblFotoPlaceholder.setManaged(false);
                    }
                });
                imgProduto.setImage(image);
            } catch (Exception e) {
                baixarImagemComHttpClient(urlLimpa);
            }
        } else {
            imgProduto.setImage(null);
            lblFotoPlaceholder.setText("Nenhuma foto carregada\nClique em 'Buscar na Internet' acima");
            lblFotoPlaceholder.setVisible(true);
            lblFotoPlaceholder.setManaged(true);
        }
    }

    private void baixarImagemComHttpClient(String url) {
        Thread th = new Thread(() -> {
            try {
                java.net.http.HttpClient client = java.net.http.HttpClient.newBuilder()
                        .connectTimeout(java.time.Duration.ofSeconds(6))
                        .followRedirects(java.net.http.HttpClient.Redirect.ALWAYS)
                        .build();

                java.net.http.HttpRequest req = java.net.http.HttpRequest.newBuilder()
                        .uri(java.net.URI.create(url))
                        .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                        .header("Accept", "image/avif,image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8")
                        .timeout(java.time.Duration.ofSeconds(8))
                        .GET()
                        .build();

                java.net.http.HttpResponse<byte[]> resp = client.send(req, java.net.http.HttpResponse.BodyHandlers.ofByteArray());
                if (resp.statusCode() == 200 && resp.body().length > 0) {
                    javafx.application.Platform.runLater(() -> {
                        try {
                            Image fallbackImg = new Image(new java.io.ByteArrayInputStream(resp.body()));
                            if (!fallbackImg.isError()) {
                                imgProduto.setImage(fallbackImg);
                                lblFotoPlaceholder.setVisible(false);
                                lblFotoPlaceholder.setManaged(false);
                                return;
                            }
                        } catch (Exception ignored) {}
                        exibirErroImagem();
                    });
                } else {
                    javafx.application.Platform.runLater(this::exibirErroImagem);
                }
            } catch (Exception e) {
                javafx.application.Platform.runLater(this::exibirErroImagem);
            }
        }, "SWStock-ImageLoader");
        th.setDaemon(true);
        th.start();
    }

    private void exibirErroImagem() {
        lblFotoPlaceholder.setText("Não foi possível carregar a imagem da URL.");
        lblFotoPlaceholder.setVisible(true);
        lblFotoPlaceholder.setManaged(true);
        imgProduto.setImage(null);
    }

    private void mostrarAlerta(Alert.AlertType tipo, String titulo, String msg) {
        Alert alert = new Alert(tipo);
        alert.setTitle(titulo);
        alert.setHeaderText(null);
        alert.setContentText(msg);
        alert.showAndWait();
    }
}
