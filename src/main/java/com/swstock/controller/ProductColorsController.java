package com.swstock.controller;

import com.swstock.database.FuncionarioDAO;
import com.swstock.database.ProdutoCorDAO;
import com.swstock.database.ProdutoDAO;
import com.swstock.database.ProdutoSubcategoriaDAO;
import com.swstock.model.Produto;
import com.swstock.model.ProdutoCor;
import com.swstock.model.ProdutoSubcategoria;
import com.swstock.util.DialogHelper;
import com.swstock.util.StockThresholdManager;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.StringConverter;

import java.sql.SQLException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Controlador para o modal de gerenciamento de cores/variações de um produto,
 * com suporte completo a vínculo por subcategorias múltiplas.
 */
public class ProductColorsController {

    private static final Logger LOGGER = Logger.getLogger(ProductColorsController.class.getName());
    private static final String FILTRO_TODAS_SUBCATEGORIAS = "Todas as Subcategorias";

    @FXML private Label lblTituloProduto;
    @FXML private Label lblSubtituloCodigo;
    @FXML private Label lblTotalCoresContador;
    @FXML private Button btnResponsavelSessao;

    @FXML private HBox boxFiltroSubcategoria;
    @FXML private ComboBox<String> cbFiltroSubcategoria;
    @FXML private ComboBox<ProdutoSubcategoria> cbSubcategoriaCor;
    @FXML private TextField txtNomeCor;
    @FXML private TextField txtQtdInicial;
    @FXML private Button btnAdicionar;

    @FXML private TableView<ProdutoCor> tblCores;
    @FXML private TableColumn<ProdutoCor, String> colNomeCor;
    @FXML private TableColumn<ProdutoCor, String> colSubcategoriaCor;
    @FXML private TableColumn<ProdutoCor, String> colQtdCor;
    @FXML private TableColumn<ProdutoCor, String> colStatusCor;
    @FXML private TableColumn<ProdutoCor, Void> colAcoesCor;

    @FXML private Label lblTotalEstoqueSoma;
    @FXML private Button btnDefinirAtiva;
    @FXML private VBox boxQuickOperator;
    @FXML private FlowPane flowOperadoresRapidos;
    @FXML private Label lblStatusResponsavelCor;

    private Produto produto;
    private ProdutoCorDAO produtoCorDAO;
    private ProdutoDAO produtoDAO;
    private ProdutoSubcategoriaDAO produtoSubcategoriaDAO;
    private ProdutoSubcategoria subcategoriaInicial;
    private Stage stage;
    private Consumer<ProdutoCor> onCorSelecionadaCallback;
    private Runnable onModificacaoCallback;
    private final ToggleGroup toggleGroupOperadores = new ToggleGroup();
    private String responsavelSelecionado = null;

    private final List<ProdutoCor> todasCoresProduto = new ArrayList<>();
    private final ObservableList<ProdutoCor> coresList = FXCollections.observableArrayList();
    private final ObservableList<ProdutoSubcategoria> subcategoriasProduto = FXCollections.observableArrayList();

    @FXML
    public void initialize() {
        if (txtNomeCor != null) {
            com.swstock.util.DeadKeyHelper.attach(txtNomeCor);
        }
        if (txtQtdInicial != null) {
            txtQtdInicial.textProperty().addListener((obs, oldVal, newVal) -> {
                if (!newVal.matches("\\d*")) {
                    txtQtdInicial.setText(newVal.replaceAll("[^\\d]", ""));
                }
            });
        }

        if (cbSubcategoriaCor != null) {
            cbSubcategoriaCor.setConverter(new StringConverter<>() {
                @Override
                public String toString(ProdutoSubcategoria sub) {
                    return sub != null ? sub.getNomeSubcategoria() : "";
                }

                @Override
                public ProdutoSubcategoria fromString(String string) {
                    if (string == null) return null;
                    return subcategoriasProduto.stream()
                            .filter(s -> s.getNomeSubcategoria().equalsIgnoreCase(string.trim()))
                            .findFirst()
                            .orElse(null);
                }
            });
        }

        if (cbFiltroSubcategoria != null) {
            cbFiltroSubcategoria.valueProperty().addListener((obs, o, n) -> aplicarFiltroTabela());
        }

        configurarBadgeResponsavel();
        configurarSeletorOperadoresRapidos();
        configurarTabela();
    }

    private void configurarSeletorOperadoresRapidos() {
        toggleGroupOperadores.selectedToggleProperty().addListener((obs, o, n) -> {
            if (n instanceof ToggleButton tb && tb.getUserData() instanceof String nomeOp && !nomeOp.isBlank()) {
                this.responsavelSelecionado = nomeOp.trim();
            } else {
                this.responsavelSelecionado = null;
            }
            atualizarVisualOperadorRapido();
        });
        carregarOperadoresRapidos();
    }

    public void carregarOperadoresRapidos() {
        if (flowOperadoresRapidos == null) return;
        String anterior = this.responsavelSelecionado;
        flowOperadoresRapidos.getChildren().clear();
        toggleGroupOperadores.getToggles().clear();

        com.swstock.database.DatabaseManager dbManager = (produtoCorDAO != null && produtoCorDAO.getDatabaseManager() != null)
                ? produtoCorDAO.getDatabaseManager()
                : (produtoDAO != null && produtoDAO.getDatabaseManager() != null ? produtoDAO.getDatabaseManager() : null);
        FuncionarioDAO fdao = dbManager != null ? new FuncionarioDAO(dbManager) : new FuncionarioDAO();
        for (String op : DialogHelper.listarOperadoresFormatados(fdao)) {
            ToggleButton chip = new ToggleButton(op);
            chip.setUserData(op);
            chip.setToggleGroup(toggleGroupOperadores);
            chip.getStyleClass().add("quick-operator-chip");
            chip.setFocusTraversable(false);
            flowOperadoresRapidos.getChildren().add(chip);
        }
        if (anterior != null) {
            selecionarOperadorRapido(anterior);
        } else {
            atualizarVisualOperadorRapido();
        }
    }

    public void selecionarOperadorRapido(String operador) {
        if (operador == null || operador.isBlank()) {
            toggleGroupOperadores.selectToggle(null);
            this.responsavelSelecionado = null;
            atualizarVisualOperadorRapido();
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

    private void atualizarVisualOperadorRapido() {
        boolean sel = responsavelSelecionado != null && !responsavelSelecionado.isBlank();
        if (boxQuickOperator != null) {
            boxQuickOperator.getStyleClass().removeAll("quick-operator-strip-pending", "quick-operator-strip-selected");
            boxQuickOperator.getStyleClass().add(sel ? "quick-operator-strip-selected" : "quick-operator-strip-pending");
        }
        if (lblStatusResponsavelCor != null) {
            lblStatusResponsavelCor.getStyleClass().removeAll("operator-lock-pill-pending", "operator-lock-pill-ok");
            lblStatusResponsavelCor.getStyleClass().add(sel ? "operator-lock-pill-ok" : "operator-lock-pill-pending");
            lblStatusResponsavelCor.setText(sel ? "✓ " + responsavelSelecionado : "Selecione quem editou");
        }
    }

    private Optional<String> obterResponsavelParaAlteracao(String titulo, String header) {
        if (responsavelSelecionado != null && !responsavelSelecionado.isBlank()) {
            return Optional.of(responsavelSelecionado.trim());
        }
        com.swstock.database.DatabaseManager dbManager = (produtoCorDAO != null && produtoCorDAO.getDatabaseManager() != null)
                ? produtoCorDAO.getDatabaseManager()
                : (produtoDAO != null && produtoDAO.getDatabaseManager() != null ? produtoDAO.getDatabaseManager() : null);
        Optional<String> opt = DialogHelper.solicitarResponsavelComBotoesRapidos(
                stage != null ? stage : (tblCores != null && tblCores.getScene() != null ? tblCores.getScene().getWindow() : null),
                titulo,
                header,
                "Salvar Alteração",
                dbManager
        );
        opt.ifPresent(this::selecionarOperadorRapido);
        return opt;
    }

    private void configurarBadgeResponsavel() {
        if (btnResponsavelSessao != null) {
            btnResponsavelSessao.setText("👤 Responsável: " + com.swstock.util.SessionManager.getInstance().getResponsavelAtual());
            com.swstock.util.SessionManager.getInstance().responsavelAtualProperty().addListener((obs, oldVal, newVal) -> {
                btnResponsavelSessao.setText("👤 Responsável: " + (newVal != null ? newVal : "Administrador"));
            });
            btnResponsavelSessao.setTooltip(new Tooltip("Responsável ativo na sessão. Clique para alternar."));
        }
    }

    @FXML
    private void handleTrocarResponsavel() {
        javafx.stage.Window owner = stage != null ? stage : (btnResponsavelSessao != null && btnResponsavelSessao.getScene() != null ? btnResponsavelSessao.getScene().getWindow() : null);
        com.swstock.util.SessionManager.getInstance().trocarResponsavel(owner);
    }

    private void configurarTabela() {
        tblCores.setFixedCellSize(40.0);

        colNomeCor.setCellValueFactory(cell -> new SimpleStringProperty(cell.getValue().getNomeCor()));
        colNomeCor.setCellFactory(column -> new TableCell<>() {
            {
                setAlignment(Pos.CENTER_LEFT);
            }

            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                } else {
                    setText(item);
                    setStyle("-fx-font-weight: bold; -fx-text-fill: #1E293B;");
                }
            }
        });

        if (colSubcategoriaCor != null) {
            colSubcategoriaCor.setCellValueFactory(cell -> new SimpleStringProperty(
                    cell.getValue().getNomeSubcategoria() != null ? cell.getValue().getNomeSubcategoria() : ""
            ));
            colSubcategoriaCor.setCellFactory(column -> new TableCell<>() {
                private final Button btnSub = new Button();
                private final HBox box = new HBox(btnSub);

                {
                    box.setAlignment(Pos.CENTER);
                    setAlignment(Pos.CENTER);
                    btnSub.setOnAction(e -> {
                        int idx = getIndex();
                        if (idx >= 0 && idx < getTableView().getItems().size() && !subcategoriasProduto.isEmpty()) {
                            ProdutoCor cor = getTableView().getItems().get(idx);
                            abrirDialogoVincularSubcategoria(cor);
                        }
                    });
                }

                @Override
                protected void updateItem(String item, boolean empty) {
                    super.updateItem(item, empty);
                    if (empty) {
                        setGraphic(null);
                        setText(null);
                        return;
                    }
                    if (subcategoriasProduto.isEmpty()) {
                        setGraphic(null);
                        setText("-");
                        setStyle("-fx-text-fill: #94A3B8;");
                        return;
                    }
                    setText(null);
                    if (item != null && !item.isBlank()) {
                        btnSub.setText(item + " ✎");
                        btnSub.setStyle("-fx-background-color: #F3E8FF; -fx-text-fill: #6B21A8; -fx-border-color: #D8B4FE; -fx-border-radius: 10px; -fx-background-radius: 10px; -fx-font-weight: bold; -fx-font-size: 10.5px; -fx-padding: 3px 9px; -fx-cursor: hand;");
                        btnSub.setTooltip(new Tooltip("Clique para trocar a subcategoria desta cor"));
                    } else {
                        btnSub.setText("Vincular Subcat. ✎");
                        btnSub.setStyle("-fx-background-color: #FEF3C7; -fx-text-fill: #B45309; -fx-border-color: #FCD34D; -fx-border-radius: 10px; -fx-background-radius: 10px; -fx-font-weight: bold; -fx-font-size: 10.5px; -fx-padding: 3px 9px; -fx-cursor: hand;");
                        btnSub.setTooltip(new Tooltip("Clique para conectar esta cor a uma subcategoria"));
                    }
                    setGraphic(box);
                }
            });
        }

        colQtdCor.setCellValueFactory(cell -> new SimpleStringProperty(cell.getValue().getQuantidade() + " un."));
        colQtdCor.setCellFactory(column -> new TableCell<>() {
            {
                setAlignment(Pos.CENTER);
            }

            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setStyle("");
                } else {
                    int idx = getIndex();
                    ProdutoCor cor = (idx >= 0 && idx < getTableView().getItems().size())
                            ? getTableView().getItems().get(idx)
                            : null;
                    setText(item);
                    setStyle("-fx-font-weight: bold; -fx-text-fill: " + StockThresholdManager.getInstance().getCorTextoEstoque(cor, produto) + ";");
                }
            }
        });

        colStatusCor.setCellValueFactory(cell -> new SimpleStringProperty(
                StockThresholdManager.getInstance().getStatusTexto(cell.getValue(), produto)
        ));
        colStatusCor.setCellFactory(column -> new TableCell<>() {
            private final Label badge = new Label();
            private final Tooltip tip = new Tooltip();
            private final HBox box = new HBox(badge);

            {
                box.setAlignment(Pos.CENTER);
                setAlignment(Pos.CENTER);
                badge.setTooltip(tip);
            }

            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setGraphic(null);
                    setText(null);
                } else {
                    int idx = getIndex();
                    ProdutoCor cor = (idx >= 0 && idx < getTableView().getItems().size())
                            ? getTableView().getItems().get(idx)
                            : null;
                    StockThresholdManager tm = StockThresholdManager.getInstance();
                    badge.setText(item);
                    badge.getStyleClass().setAll("label", tm.getBadgeStyleClass(cor, produto));
                    String origem = (cor != null && cor.hasLimiteEstoquePersonalizado())
                            ? "Limite próprio desta cor: "
                            : ((produto != null && produto.hasLimiteEstoquePersonalizado()) ? "Limite do produto: " : "Padrão global: ");
                    tip.setText(origem + StockThresholdManager.formatarResumoLimites(
                            tm.getLimiteRuimEfetivo(cor, produto),
                            tm.getLimiteBaixoEfetivo(cor, produto),
                            tm.getLimiteBomEfetivo(cor, produto)));
                    setGraphic(box);
                    setText(null);
                }
            }
        });

        colAcoesCor.setCellFactory(column -> new TableCell<>() {
            private final Button btnMinus = new Button("-");
            private final Button btnPlus = new Button("+");
            private final Button btnLimites = new Button("Limites");
            private final Button btnExcluir = new Button("Excluir");
            private final HBox container = new HBox(5, btnMinus, btnPlus, btnLimites, btnExcluir);

            {
                container.setAlignment(Pos.CENTER);
                btnMinus.setStyle("-fx-background-color: #E2E8F0; -fx-font-weight: bold; -fx-padding: 3px 8px; -fx-cursor: hand; -fx-background-radius: 4px;");
                btnPlus.setStyle("-fx-background-color: #DBEAFE; -fx-text-fill: #1E40AF; -fx-font-weight: bold; -fx-padding: 3px 8px; -fx-cursor: hand; -fx-background-radius: 4px;");
                btnLimites.setStyle("-fx-background-color: #FFF7ED; -fx-text-fill: #C2410C; -fx-border-color: #FDBA74; -fx-border-radius: 4px; -fx-font-weight: bold; -fx-font-size: 10px; -fx-padding: 3px 7px; -fx-cursor: hand; -fx-background-radius: 4px;");
                btnLimites.setTooltip(new Tooltip("Definir limites individuais (Verde / Laranja / Vermelho) para esta cor"));
                btnExcluir.setStyle("-fx-background-color: #FEE2E2; -fx-text-fill: #DC2626; -fx-font-weight: bold; -fx-font-size: 10px; -fx-padding: 4px 8px; -fx-cursor: hand; -fx-background-radius: 4px;");

                btnLimites.setOnAction(e -> {
                    ProdutoCor cor = getItemCor();
                    if (cor != null) {
                        javafx.stage.Window owner = stage != null ? stage : (tblCores != null && tblCores.getScene() != null ? tblCores.getScene().getWindow() : null);
                        StockThresholdManager.getInstance().abrirModalLimitesCor(owner, produto, cor, produtoCorDAO, () -> {
                            recarregarCores();
                            if (tblCores != null) tblCores.refresh();
                            if (onModificacaoCallback != null) onModificacaoCallback.run();
                        });
                    }
                });

                btnMinus.setOnAction(e -> {
                    ProdutoCor cor = getItemCor();
                    if (cor != null && cor.getQuantidade() > 0) {
                        Optional<String> optResp = obterResponsavelParaAlteracao(
                                "Responsável pela Alteração",
                                "Selecione quem está diminuindo o estoque de '" + formatarRotuloCor(cor) + "':"
                        );
                        if (optResp.isPresent()) {
                            atualizarEstoqueCor(cor, cor.getQuantidade() - 1, optResp.get());
                        }
                    }
                });

                btnPlus.setOnAction(e -> {
                    ProdutoCor cor = getItemCor();
                    if (cor != null) {
                        Optional<String> optResp = obterResponsavelParaAlteracao(
                                "Responsável pela Alteração",
                                "Selecione quem está aumentando o estoque de '" + formatarRotuloCor(cor) + "':"
                        );
                        if (optResp.isPresent()) {
                            atualizarEstoqueCor(cor, cor.getQuantidade() + 1, optResp.get());
                        }
                    }
                });

                btnExcluir.setOnAction(e -> {
                    ProdutoCor cor = getItemCor();
                    if (cor != null) {
                        confirmarExclusaoCor(cor);
                    }
                });
            }

            private ProdutoCor getItemCor() {
                int index = getIndex();
                if (index >= 0 && index < getTableView().getItems().size()) {
                    return getTableView().getItems().get(index);
                }
                return null;
            }

            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                setGraphic(empty ? null : container);
            }
        });

        tblCores.setItems(coresList);

        com.swstock.database.DatabaseManager dbManager = (produtoCorDAO != null && produtoCorDAO.getDatabaseManager() != null)
                ? produtoCorDAO.getDatabaseManager()
                : (produtoDAO != null && produtoDAO.getDatabaseManager() != null ? produtoDAO.getDatabaseManager() : com.swstock.database.DatabaseManager.getInstance());
        com.swstock.util.TablePreferencesHelper.vincular(tblCores, "produto_cores", dbManager);

        tblCores.addEventFilter(KeyEvent.KEY_PRESSED, this::handleKeyNavigationCor);

        tblCores.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER) {
                handleDefinirAtiva();
                event.consume();
            }
        });

        tblCores.setRowFactory(tv -> {
            TableRow<ProdutoCor> row = new TableRow<>();
            row.setOnMouseClicked(event -> {
                if (event.getClickCount() == 2 && !row.isEmpty()) {
                    handleDefinirAtiva();
                }
            });
            return row;
        });
    }

    private String formatarRotuloCor(ProdutoCor cor) {
        if (cor == null) return "";
        if (cor.getNomeSubcategoria() != null && !cor.getNomeSubcategoria().isBlank()) {
            return cor.getNomeCor() + " (" + cor.getNomeSubcategoria() + ")";
        }
        return cor.getNomeCor();
    }

    private void abrirDialogoVincularSubcategoria(ProdutoCor cor) {
        if (cor == null || subcategoriasProduto.isEmpty()) return;

        Dialog<ProdutoSubcategoria> dialog = new Dialog<>();
        dialog.setTitle("Vincular Cor à Subcategoria");
        dialog.setHeaderText("Escolha a subcategoria da cor '" + cor.getNomeCor() + "':");
        if (stage != null) {
            dialog.initOwner(stage);
        }

        ButtonType btnConfirmar = new ButtonType("Salvar Vínculo", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(btnConfirmar, ButtonType.CANCEL);

        VBox content = new VBox(10);
        content.setPadding(new Insets(14, 16, 10, 16));
        Label lblInfo = new Label("Clique na subcategoria correspondente:");
        lblInfo.setStyle("-fx-font-weight: bold; -fx-font-size: 12px; -fx-text-fill: #1E293B;");

        FlowPane flowSubs = new FlowPane(8, 8);
        flowSubs.setPrefWrapLength(420);
        ToggleGroup group = new ToggleGroup();

        for (ProdutoSubcategoria sub : subcategoriasProduto) {
            ToggleButton chip = new ToggleButton(sub.getNomeSubcategoria());
            chip.setUserData(sub);
            chip.setToggleGroup(group);
            chip.getStyleClass().add("quick-operator-chip");
            if (Objects.equals(sub.getId(), cor.getSubcategoriaId())) {
                chip.setSelected(true);
            }
            flowSubs.getChildren().add(chip);
        }

        Node okBtn = dialog.getDialogPane().lookupButton(btnConfirmar);
        if (okBtn != null) {
            okBtn.setDisable(group.getSelectedToggle() == null);
            group.selectedToggleProperty().addListener((obs, o, n) -> okBtn.setDisable(n == null));
        }

        content.getChildren().addAll(lblInfo, flowSubs);
        dialog.getDialogPane().setContent(content);
        if (stage != null && stage.getScene() != null) {
            dialog.getDialogPane().getStylesheets().addAll(stage.getScene().getStylesheets());
        }

        dialog.setResultConverter(bt -> {
            if (bt == btnConfirmar && group.getSelectedToggle() instanceof ToggleButton tb
                    && tb.getUserData() instanceof ProdutoSubcategoria escolhida) {
                return escolhida;
            }
            return null;
        });

        Optional<ProdutoSubcategoria> optSub = dialog.showAndWait();
        if (optSub.isEmpty()) return;

        ProdutoSubcategoria novaSub = optSub.get();
        if (Objects.equals(novaSub.getId(), cor.getSubcategoriaId())) {
            return;
        }

        Optional<String> optResp = obterResponsavelParaAlteracao(
                "Responsável pelo Vínculo",
                "Selecione quem está vinculando a cor '" + cor.getNomeCor() + "' à subcategoria '" + novaSub.getNomeSubcategoria() + "':"
        );
        if (optResp.isEmpty()) return;

        try {
            boolean ok = produtoCorDAO.updateSubcategoriaCor(cor.getId(), novaSub.getId(), optResp.get());
            if (ok) {
                recarregarCores();
            }
        } catch (SQLException e) {
            if (e.getMessage() != null && e.getMessage().contains("UNIQUE")) {
                mostrarAlerta(Alert.AlertType.WARNING, "Cor Duplicada na Subcategoria",
                        "Já existe uma cor '" + cor.getNomeCor() + "' cadastrada na subcategoria '" + novaSub.getNomeSubcategoria() + "'.");
            } else {
                LOGGER.log(Level.SEVERE, "Erro ao vincular subcategoria da cor.", e);
                mostrarAlerta(Alert.AlertType.ERROR, "Erro", "Falha ao vincular subcategoria: " + e.getMessage());
            }
        }
    }

    private long lastKeyTime = 0;
    private String typedPrefix = "";

    public void configurarAtalhosTeclado(Parent root) {
        if (root != null) {
            root.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
                Node focusOwner = root.getScene() != null ? root.getScene().getFocusOwner() : null;
                if (focusOwner instanceof TextInputControl) {
                    return;
                }
                if (event.getCode().isLetterKey() || (event.getText() != null && !event.getText().isEmpty() && Character.isLetter(event.getText().charAt(0)))) {
                    handleKeyNavigationCor(event);
                }
            });
        }
    }

    public void handleKeyNavigationCor(KeyEvent event) {
        if (event == null || event.isAltDown() || event.isControlDown() || event.isMetaDown()) {
            return;
        }

        if (coresList.isEmpty()) return;

        int currentIndex = tblCores.getSelectionModel().getSelectedIndex();
        int targetIndex = calcularProximoIndiceCor(coresList, currentIndex, event.getText(), event.getCode(), System.currentTimeMillis());

        if (targetIndex != -1) {
            tblCores.getSelectionModel().select(targetIndex);
            tblCores.scrollTo(targetIndex);
            event.consume();
        }
    }

    public int calcularProximoIndiceCor(List<ProdutoCor> items, int currentIndex, String keyChar, KeyCode keyCode, long eventTime) {
        if (items == null || items.isEmpty()) return -1;

        if (keyChar == null || keyChar.isEmpty()) {
            if (keyCode != null && keyCode.isLetterKey()) {
                keyChar = keyCode.name().toLowerCase();
            }
        }

        if (keyChar == null || keyChar.isEmpty()) {
            if (keyCode == KeyCode.BACK_SPACE) {
                if (!typedPrefix.isEmpty()) {
                    typedPrefix = typedPrefix.substring(0, typedPrefix.length() - 1);
                    lastKeyTime = eventTime;
                }
            }
            return -1;
        }

        char ch = keyChar.charAt(0);
        if (!Character.isLetterOrDigit(ch) && ch != ' ') {
            return -1;
        }

        boolean sameKeyAgain = (eventTime - lastKeyTime < 1500) && typedPrefix.length() == 1 &&
                stripAccents(typedPrefix).equalsIgnoreCase(stripAccents(String.valueOf(ch)));

        if (eventTime - lastKeyTime > 1500) {
            typedPrefix = String.valueOf(ch);
        } else if (!sameKeyAgain) {
            typedPrefix += ch;
        }
        lastKeyTime = eventTime;

        int targetIndex = -1;

        if (sameKeyAgain || typedPrefix.length() == 1) {
            String searchChar = stripAccents(String.valueOf(ch)).toLowerCase();
            for (int i = currentIndex + 1; i < items.size(); i++) {
                String nome = stripAccents(items.get(i).getNomeCor()).toLowerCase().trim();
                if (nome.startsWith(searchChar)) {
                    targetIndex = i;
                    break;
                }
            }
            if (targetIndex == -1) {
                for (int i = 0; i <= currentIndex && i < items.size(); i++) {
                    String nome = stripAccents(items.get(i).getNomeCor()).toLowerCase().trim();
                    if (nome.startsWith(searchChar)) {
                        targetIndex = i;
                        break;
                    }
                }
            }
        } else {
            String searchPrefix = stripAccents(typedPrefix).toLowerCase().trim();
            for (int i = 0; i < items.size(); i++) {
                String nome = stripAccents(items.get(i).getNomeCor()).toLowerCase().trim();
                if (nome.startsWith(searchPrefix)) {
                    targetIndex = i;
                    break;
                }
            }
        }

        return targetIndex;
    }

    public static String stripAccents(String s) {
        if (s == null) return "";
        String normalized = Normalizer.normalize(s, Normalizer.Form.NFD);
        return normalized.replaceAll("\\p{M}", "");
    }

    public void setDialogStage(Stage stage) {
        this.stage = stage;
    }

    public void setProdutoCorDAO(ProdutoCorDAO produtoCorDAO) {
        this.produtoCorDAO = produtoCorDAO;
    }

    public void setProdutoDAO(ProdutoDAO produtoDAO) {
        this.produtoDAO = produtoDAO;
    }

    public void setProdutoSubcategoriaDAO(ProdutoSubcategoriaDAO produtoSubcategoriaDAO) {
        this.produtoSubcategoriaDAO = produtoSubcategoriaDAO;
    }

    public void setSubcategoriaInicial(ProdutoSubcategoria subcategoriaInicial) {
        this.subcategoriaInicial = subcategoriaInicial;
    }

    public void setOnCorSelecionadaCallback(Consumer<ProdutoCor> callback) {
        this.onCorSelecionadaCallback = callback;
    }

    public void setOnModificacaoCallback(Runnable callback) {
        this.onModificacaoCallback = callback;
    }

    public void setProduto(Produto produto) {
        this.produto = produto;
        if (this.produtoCorDAO == null) {
            this.produtoCorDAO = new ProdutoCorDAO();
        }
        if (this.produtoDAO == null) {
            this.produtoDAO = new ProdutoDAO();
        }
        if (this.produtoSubcategoriaDAO == null) {
            com.swstock.database.DatabaseManager db = produtoCorDAO.getDatabaseManager() != null
                    ? produtoCorDAO.getDatabaseManager()
                    : produtoDAO.getDatabaseManager();
            this.produtoSubcategoriaDAO = db != null ? new ProdutoSubcategoriaDAO(db) : new ProdutoSubcategoriaDAO();
        }

        if (produto != null) {
            lblTituloProduto.setText(produto.getNome() != null ? produto.getNome() : "Sem Nome");
            lblSubtituloCodigo.setText("CÓDIGO: #" + (produto.getCodigoLoja() != null ? produto.getCodigoLoja() : "N/A"));
            carregarOperadoresRapidos();
            carregarSubcategoriasDisponiveis();
            recarregarCores();
        }
    }

    private void carregarSubcategoriasDisponiveis() {
        subcategoriasProduto.clear();
        if (produto != null && produto.getId() != null && produtoSubcategoriaDAO != null) {
            try {
                subcategoriasProduto.addAll(produtoSubcategoriaDAO.findByProdutoId(produto.getId()));
            } catch (SQLException e) {
                LOGGER.log(Level.WARNING, "Erro ao carregar subcategorias no modal de cores.", e);
            }
        }

        boolean possuiSubs = !subcategoriasProduto.isEmpty();
        if (cbSubcategoriaCor != null) {
            cbSubcategoriaCor.setVisible(possuiSubs);
            cbSubcategoriaCor.setManaged(possuiSubs);
            cbSubcategoriaCor.setItems(subcategoriasProduto);
            if (possuiSubs) {
                ProdutoSubcategoria alvo = null;
                if (subcategoriaInicial != null) {
                    for (ProdutoSubcategoria s : subcategoriasProduto) {
                        if (Objects.equals(s.getId(), subcategoriaInicial.getId())) {
                            alvo = s;
                            break;
                        }
                    }
                }
                if (alvo == null && subcategoriasProduto.size() == 1) {
                    alvo = subcategoriasProduto.get(0);
                }
                // Com várias subcategorias, exige escolha explícita para evitar
                // cadastrar silenciosamente a cor na primeira opção.
                cbSubcategoriaCor.setValue(alvo);
            }
        }

        if (boxFiltroSubcategoria != null && cbFiltroSubcategoria != null) {
            boolean mostrarFiltro = subcategoriasProduto.size() > 1;
            boxFiltroSubcategoria.setVisible(mostrarFiltro);
            boxFiltroSubcategoria.setManaged(mostrarFiltro);
            List<String> opcoesFiltro = new ArrayList<>();
            opcoesFiltro.add(FILTRO_TODAS_SUBCATEGORIAS);
            for (ProdutoSubcategoria s : subcategoriasProduto) {
                opcoesFiltro.add(s.getNomeSubcategoria());
            }
            cbFiltroSubcategoria.setItems(FXCollections.observableArrayList(opcoesFiltro));
            cbFiltroSubcategoria.setValue(FILTRO_TODAS_SUBCATEGORIAS);
        }

        if (colSubcategoriaCor != null) {
            colSubcategoriaCor.setVisible(possuiSubs);
        }
    }

    private void aplicarFiltroTabela() {
        String filtro = cbFiltroSubcategoria != null ? cbFiltroSubcategoria.getValue() : FILTRO_TODAS_SUBCATEGORIAS;
        if (filtro == null || FILTRO_TODAS_SUBCATEGORIAS.equalsIgnoreCase(filtro)) {
            coresList.setAll(todasCoresProduto);
        } else {
            List<ProdutoCor> filtradas = new ArrayList<>();
            for (ProdutoCor c : todasCoresProduto) {
                if (c.getNomeSubcategoria() != null && c.getNomeSubcategoria().equalsIgnoreCase(filtro)) {
                    filtradas.add(c);
                }
            }
            coresList.setAll(filtradas);

            // Sincroniza também o seletor de cadastro rápido com a subcategoria filtrada
            if (cbSubcategoriaCor != null) {
                for (ProdutoSubcategoria s : subcategoriasProduto) {
                    if (s.getNomeSubcategoria().equalsIgnoreCase(filtro)) {
                        cbSubcategoriaCor.setValue(s);
                        break;
                    }
                }
            }
        }

        int somaVisivel = coresList.stream().mapToInt(ProdutoCor::getQuantidade).sum();
        int somaGeral = todasCoresProduto.stream().mapToInt(ProdutoCor::getQuantidade).sum();
        lblTotalCoresContador.setText(todasCoresProduto.size() + " Cor(es) cadastrada(s)");
        if (coresList.size() != todasCoresProduto.size()) {
            lblTotalEstoqueSoma.setText("Subtotal (" + filtro + "): " + somaVisivel + " un.  |  Total em cores: " + somaGeral + " un.");
        } else {
            lblTotalEstoqueSoma.setText("Total acumulado em cores: " + somaGeral + " un.");
        }
        if (tblCores != null) {
            tblCores.refresh();
        }
    }

    public void recarregarCores() {
        if (produto == null || produto.getId() == null) {
            return;
        }
        try {
            todasCoresProduto.clear();
            todasCoresProduto.addAll(produtoCorDAO.findByProdutoId(produto.getId()));

            if (!todasCoresProduto.isEmpty() || !subcategoriasProduto.isEmpty()) {
                int totalConsolidado = produtoCorDAO.sincronizarEstoquesSubcategoriasEProduto(produto.getId());
                produto.setQuantidade(totalConsolidado);
            }

            aplicarFiltroTabela();

            if (onModificacaoCallback != null) {
                onModificacaoCallback.run();
            }
        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "Erro ao carregar cores do produto.", e);
            mostrarAlerta(Alert.AlertType.ERROR, "Erro", "Falha ao carregar lista de cores: " + e.getMessage());
        }
    }

    @FXML
    private void handleAdicionarCor() {
        if (produto == null || produto.getId() == null) {
            mostrarAlerta(Alert.AlertType.WARNING, "Aviso", "Salve o produto antes de cadastrar cores.");
            return;
        }

        String nome = txtNomeCor.getText() != null ? txtNomeCor.getText().trim() : "";
        if (nome.isEmpty()) {
            mostrarAlerta(Alert.AlertType.WARNING, "Campo Obrigatório", "Informe o nome da cor.");
            txtNomeCor.requestFocus();
            return;
        }

        Integer subIdEscolhida = null;
        String nomeSubEscolhida = null;
        if (!subcategoriasProduto.isEmpty()) {
            ProdutoSubcategoria subSel = cbSubcategoriaCor != null ? cbSubcategoriaCor.getValue() : null;
            if (subSel == null) {
                mostrarAlerta(Alert.AlertType.WARNING, "Subcategoria Obrigatória",
                        "Este produto possui subcategorias. Selecione a subcategoria à qual esta cor pertence.");
                if (cbSubcategoriaCor != null) cbSubcategoriaCor.requestFocus();
                return;
            }
            subIdEscolhida = subSel.getId();
            nomeSubEscolhida = subSel.getNomeSubcategoria();
        }

        int qtd = 0;
        try {
            if (txtQtdInicial.getText() != null && !txtQtdInicial.getText().trim().isEmpty()) {
                qtd = Integer.parseInt(txtQtdInicial.getText().trim());
            }
        } catch (NumberFormatException ignored) {}

        String descCor = nomeSubEscolhida != null ? (nome.toUpperCase() + " (" + nomeSubEscolhida + ")") : nome.toUpperCase();
        Optional<String> optResp = obterResponsavelParaAlteracao(
                "Responsável pelo Cadastro da Cor",
                "Selecione quem está adicionando a cor '" + descCor + "':"
        );
        if (optResp.isEmpty()) {
            return;
        }
        String responsavel = optResp.get();

        try {
            boolean inserido = produtoCorDAO.addCor(produto.getId(), subIdEscolhida, nome, qtd, responsavel);
            if (inserido) {
                txtNomeCor.clear();
                txtQtdInicial.setText("0");
                recarregarCores();
            } else {
                mostrarAlerta(Alert.AlertType.ERROR, "Erro", "Não foi possível cadastrar a cor.");
            }
        } catch (SQLException e) {
            if (e.getMessage() != null && e.getMessage().contains("UNIQUE")) {
                String msgDup = nomeSubEscolhida != null
                        ? "A cor '" + nome.toUpperCase() + "' já está cadastrada na subcategoria '" + nomeSubEscolhida + "'."
                        : "Esta cor já está cadastrada para este produto.";
                mostrarAlerta(Alert.AlertType.WARNING, "Cor Duplicada", msgDup);
            } else {
                LOGGER.log(Level.SEVERE, "Erro ao salvar nova cor.", e);
                mostrarAlerta(Alert.AlertType.ERROR, "Erro", "Falha ao salvar cor: " + e.getMessage());
            }
        }
    }

    private void atualizarEstoqueCor(ProdutoCor cor, int novaQtd, String responsavel) {
        try {
            boolean ok = produtoCorDAO.updateQuantidade(cor.getId(), novaQtd, null, responsavel);
            if (ok) {
                cor.setQuantidade(novaQtd);
                recarregarCores();
            }
        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "Erro ao atualizar estoque da cor.", e);
            mostrarAlerta(Alert.AlertType.ERROR, "Erro", "Falha ao atualizar estoque da cor: " + e.getMessage());
        }
    }

    private void confirmarExclusaoCor(ProdutoCor cor) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle("Excluir Cor");
        alert.setHeaderText("Excluir cor '" + formatarRotuloCor(cor) + "'?");
        alert.setContentText("O saldo de " + cor.getQuantidade() + " un. desta cor será removido do estoque.");

        Optional<ButtonType> res = alert.showAndWait();
        if (res.isPresent() && res.get() == ButtonType.OK) {
            Optional<String> optResp = obterResponsavelParaAlteracao(
                    "Responsável pela Exclusão da Cor",
                    "Selecione quem está excluindo a cor '" + formatarRotuloCor(cor) + "':"
            );
            if (optResp.isEmpty()) {
                return;
            }
            try {
                produtoCorDAO.deleteCor(cor.getId(), optResp.get());
                recarregarCores();
            } catch (SQLException e) {
                LOGGER.log(Level.SEVERE, "Erro ao excluir cor.", e);
                mostrarAlerta(Alert.AlertType.ERROR, "Erro", "Falha ao excluir cor: " + e.getMessage());
            }
        }
    }

    @FXML
    private void handleDefinirAtiva() {
        ProdutoCor selecionada = tblCores.getSelectionModel().getSelectedItem();
        if (selecionada != null) {
            if (onCorSelecionadaCallback != null) {
                onCorSelecionadaCallback.accept(selecionada);
            }
            if (stage != null) {
                stage.close();
            }
        } else {
            mostrarAlerta(Alert.AlertType.INFORMATION, "Seleção", "Selecione uma cor na tabela para definir como ativa.");
        }
    }

    @FXML
    private void handleFechar() {
        if (stage != null) {
            stage.close();
        }
    }

    private void mostrarAlerta(Alert.AlertType tipo, String titulo, String msg) {
        Alert alert = new Alert(tipo);
        alert.setTitle(titulo);
        alert.setHeaderText(null);
        alert.setContentText(msg);
        alert.showAndWait();
    }
}
