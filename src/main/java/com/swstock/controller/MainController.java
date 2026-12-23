package com.swstock.controller;

import com.swstock.database.DatabaseManager;
import com.swstock.database.ProdutoDAO;
import com.swstock.model.Produto;
import com.swstock.service.XmlService;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Pos;
import javafx.scene.CacheHint;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.io.File;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Controller principal do SWStock.
 * Gerencia a janela central (BorderPane), menu lateral retrátil,
 * tabela de produtos com alinhamentos padronizados, grupos de fabricantes, filtros e integrações.
 */
public class MainController {

    private static final Logger LOGGER = Logger.getLogger(MainController.class.getName());

    @FXML private BorderPane rootPane;
    @FXML private VBox sidebar;
    @FXML private Button btnToggleSidebar;
    @FXML private ImageView imgLogoEmpresa;
    @FXML private Label lblHeaderStats;

    @FXML private Button btnHistoricoGeralBases;
    @FXML private Button btnBases;
    @FXML private VBox boxSubmenuBases;
    @FXML private Button btnBasesAutomotivas;
    @FXML private Button btnBasesPrediais;
    @FXML private Button btnLevantamentoBases;
    @FXML private Button btnConfiguracoes;
    @FXML private Button btnAlterarLogo;
    @FXML private Button btnResponsavelSessao;

    @FXML private TextField txtSearch;
    @FXML private Button btnNovoProduto;
    @FXML private Button btnRecarregar;
    @FXML private Label lblFiltroAtivo;
    @FXML private Button btnLimparFiltro;

    @FXML private TableView<Produto> tblProdutos;
    @FXML private TableColumn<Produto, String> colCodigoLoja;
    @FXML private TableColumn<Produto, String> colNome;
    @FXML private TableColumn<Produto, String> colGrupo;
    @FXML private TableColumn<Produto, String> colPrecoVista;
    @FXML private TableColumn<Produto, String> colPrecoPrazo;
    @FXML private TableColumn<Produto, String> colLocalizacao;
    @FXML private TableColumn<Produto, Produto> colQuantidade;
    @FXML private TableColumn<Produto, Void> colAcoes;

    @FXML private Label lblStatus;
    @FXML private Label lblTotalItens;

    @FXML private VBox kpiCardTotal;
    @FXML private VBox kpiCardDisponivel;
    @FXML private VBox kpiCardBaixo;
    @FXML private VBox kpiCardZerado;
    @FXML private Label lblKpiTotalUnidades;
    @FXML private Label lblKpiTotalProdutos;
    @FXML private Label lblKpiDisponiveis;
    @FXML private Label lblKpiBaixo;
    @FXML private Label lblKpiZerado;
    @FXML private Label lblKpiSubDisponivel;
    @FXML private Label lblKpiSubBaixo;
    @FXML private Label lblKpiSubRuim;
    @FXML private Button btnCoresEstoque;
    @FXML private Button btnCoresEstoqueSidebar;

    private final ProdutoDAO produtoDAO = new ProdutoDAO();
    private final com.swstock.database.ProdutoCorDAO produtoCorDAO = new com.swstock.database.ProdutoCorDAO(produtoDAO.getDatabaseManager());
    private final com.swstock.database.ProdutoSubcategoriaDAO produtoSubcategoriaDAO = new com.swstock.database.ProdutoSubcategoriaDAO(produtoDAO.getDatabaseManager());
    private final XmlService xmlService = new XmlService(produtoDAO);
    private final ObservableList<Produto> produtosList = FXCollections.observableArrayList();
    private final java.util.Map<Integer, com.swstock.util.StockThresholdManager.ResumoEstoqueProduto> resumosEstoquePorProduto = new java.util.HashMap<>();

    private String localizacaoFiltroAtiva = null;
    private String kpiFiltroAtivo = "TODOS";
    private final PauseTransition buscaInstantaneaPause = new PauseTransition(Duration.millis(140));

    @FXML
    public void initialize() {
        if (sidebar != null) {
            sidebar.setVisible(false);
            sidebar.setManaged(false);
        }
        if (boxSubmenuBases != null) {
            boxSubmenuBases.setVisible(false);
            boxSubmenuBases.setManaged(false);
        }
        configurarLogoEmpresa();
        configurarBadgeResponsavel();
        configurarTabela();
        configurarBuscaInstantanea();
        com.swstock.util.StockThresholdManager.getInstance().versaoLimitesProperty().addListener((obs, o, n) -> {
            carregarProdutos();
            if (tblProdutos != null) {
                tblProdutos.refresh();
            }
        });
        carregarProdutos();
    }

    private void configurarLogoEmpresa() {
        atualizarLogoCabecalho();
        com.swstock.util.LogoManager.getInstance().logoVersionProperty().addListener((obs, oldVal, newVal) -> {
            atualizarLogoCabecalho();
        });
    }

    private void atualizarLogoCabecalho() {
        if (imgLogoEmpresa == null) return;
        Image logo = com.swstock.util.LogoManager.getInstance().getLogoFxImage();
        if (logo != null && !logo.isError()) {
            imgLogoEmpresa.setImage(logo);
            imgLogoEmpresa.setVisible(true);
            imgLogoEmpresa.setManaged(true);
        } else {
            imgLogoEmpresa.setImage(null);
            imgLogoEmpresa.setVisible(false);
            imgLogoEmpresa.setManaged(false);
        }
    }

    @FXML
    private void handleAlterarLogo() {
        com.swstock.util.LogoManager.exibirDialogoGerenciarLogo(
                rootPane != null && rootPane.getScene() != null ? rootPane.getScene().getWindow() : null
        );
    }

    @FXML
    private void handleConfigurarCoresEstoque() {
        javafx.stage.Window owner = rootPane != null && rootPane.getScene() != null ? rootPane.getScene().getWindow() : null;
        com.swstock.util.StockThresholdManager.getInstance().abrirModalConfiguracao(owner, produtoDAO, () -> {
            carregarProdutos();
            if (tblProdutos != null) {
                tblProdutos.refresh();
            }
        });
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
        com.swstock.util.SessionManager.getInstance().trocarResponsavel(rootPane.getScene().getWindow());
    }

    /**
     * Configura as colunas da TableView com formatação, alinhamentos coerentes e células personalizadas.
     */
    private void configurarTabela() {
        // Altura estável permite que o VirtualFlow calcule a rolagem sem medir cada linha.
        tblProdutos.setFixedCellSize(44.0);
        tblProdutos.setCacheHint(CacheHint.SPEED);
        tblProdutos.getStyleClass().add("main-products-table");

        // CÓD. LOJA (Alinhamento à Esquerda)
        colCodigoLoja.setCellValueFactory(cell -> new SimpleStringProperty(
                cell.getValue().getCodigoLoja() != null ? cell.getValue().getCodigoLoja() : "-"
        ));
        colCodigoLoja.setCellFactory(column -> new TableCell<Produto, String>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    setText(item);
                    setAlignment(Pos.CENTER_LEFT);
                }
            }
        });

        // NOME DO PRODUTO (Alinhamento à Esquerda)
        colNome.setCellValueFactory(cell -> new SimpleStringProperty(
                cell.getValue().getNome() != null ? cell.getValue().getNome() : "-"
        ));
        colNome.setCellFactory(column -> new TableCell<Produto, String>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    setText(item);
                    setAlignment(Pos.CENTER_LEFT);
                }
            }
        });

        // GRUPO / FABRICANTE (Alinhamento à Esquerda)
        colGrupo.setCellValueFactory(cell -> new SimpleStringProperty(
                cell.getValue().getGrupo() != null && !cell.getValue().getGrupo().trim().isEmpty()
                        ? cell.getValue().getGrupo()
                        : "GERAL"
        ));
        colGrupo.setCellFactory(column -> new TableCell<Produto, String>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    setText(item);
                    setAlignment(Pos.CENTER_LEFT);
                }
            }
        });

        // VALOR À VISTA (Alinhamento à Direita - Padrão Financeiro)
        colPrecoVista.setCellValueFactory(cell -> new SimpleStringProperty(
                cell.getValue().getPrecoVistaFormatado()
        ));
        colPrecoVista.setCellFactory(column -> new TableCell<Produto, String>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    setText(item);
                    setAlignment(Pos.CENTER_RIGHT);
                }
            }
        });

        // VALOR A PRAZO (Alinhamento à Direita - Padrão Financeiro)
        colPrecoPrazo.setCellValueFactory(cell -> new SimpleStringProperty(
                cell.getValue().getPrecoPrazoFormatado()
        ));
        colPrecoPrazo.setCellFactory(column -> new TableCell<Produto, String>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    setText(item);
                    setAlignment(Pos.CENTER_RIGHT);
                }
            }
        });

        // LOCALIZAÇÃO (Alinhamento à Esquerda)
        colLocalizacao.setCellValueFactory(cell -> new SimpleStringProperty(
                cell.getValue().getLocalizacao() != null && !cell.getValue().getLocalizacao().trim().isEmpty()
                        ? cell.getValue().getLocalizacao()
                        : "-"
        ));
        colLocalizacao.setCellFactory(column -> new TableCell<Produto, String>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    setText(item);
                    setAlignment(Pos.CENTER_LEFT);
                }
            }
        });

        // QUANTIDADE (Alinhamento Centralizado com Badges)
        colQuantidade.setCellValueFactory(cell -> new SimpleObjectProperty<>(cell.getValue()));
        colQuantidade.setCellFactory(column -> new TableCell<Produto, Produto>() {
            private final Label badge = new Label();
            private final Tooltip badgeTooltip = new Tooltip();
            private final HBox container = new HBox(badge);

            {
                container.setAlignment(Pos.CENTER);
                badge.setTooltip(badgeTooltip);
            }

            @Override
            protected void updateItem(Produto p, boolean empty) {
                super.updateItem(p, empty);
                if (empty || p == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    int qtd = p.getQuantidade() != null ? p.getQuantidade() : 0;
                    com.swstock.util.StockThresholdManager tm = com.swstock.util.StockThresholdManager.getInstance();
                    com.swstock.util.StockThresholdManager.ResumoEstoqueProduto resumo =
                            (p.getId() != null && resumosEstoquePorProduto.containsKey(p.getId()))
                                    ? resumosEstoquePorProduto.get(p.getId())
                                    : tm.avaliarProduto(p, null, null);
                    badge.setText(resumo.formatarTextoBadge(qtd));
                    badge.getStyleClass().setAll("label", resumo.getBadgeStyleClass());
                    badgeTooltip.setText(resumo.formatarTooltip(p, tm));
                    setGraphic(container);
                    setText(null);
                    setAlignment(Pos.CENTER);
                }
            }
        });

        // AÇÕES (Alinhamento Centralizado)
        colAcoes.setCellFactory(param -> new TableCell<>() {
            private final Button btnDetalhes = new Button("Detalhes");
            private final Button btnMapa = new Button("Local");
            private final HBox container = new HBox(6, btnDetalhes, btnMapa);

            {
                container.setAlignment(Pos.CENTER);
                btnDetalhes.getStyleClass().add("btn-action-details");
                btnDetalhes.setOnAction(event -> {
                    Produto p = getTableView().getItems().get(getIndex());
                    abrirModalDetalhes(p);
                });

                btnMapa.setStyle("-fx-background-color: #FEF3C7; -fx-text-fill: #92400E; -fx-font-weight: bold; -fx-font-size: 11px; -fx-padding: 4px 8px; -fx-background-radius: 4px; -fx-cursor: hand;");
                btnMapa.setOnAction(event -> {
                    Produto p = getTableView().getItems().get(getIndex());
                    if (p != null && p.getLocalizacao() != null && !p.getLocalizacao().trim().isEmpty()) {
                        abrirMapaComDestaque(p.getLocalizacao());
                    } else {
                        mostrarAlerta(Alert.AlertType.INFORMATION, "Sem Localização", "Este produto não possui localização cadastrada no depósito.");
                    }
                });
            }

            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) {
                    setGraphic(null);
                } else {
                    setGraphic(container);
                    setAlignment(Pos.CENTER);
                }
            }
        });

        // Configuração de Menu de Contexto (Clique Direito) e Duplo Clique
        tblProdutos.setRowFactory(tv -> {
            TableRow<Produto> row = new TableRow<>();
            row.setCacheHint(CacheHint.SPEED);
            row.setCache(true);
            ContextMenu contextMenu = new ContextMenu();

            MenuItem itemDetalhes = new MenuItem("Ver / Editar Detalhes");
            itemDetalhes.setOnAction(event -> {
                Produto p = row.getItem();
                if (p != null) abrirModalDetalhes(p);
            });

            MenuItem itemMapa = new MenuItem("Ver Localização no Depósito (Piscando)");
            itemMapa.setOnAction(event -> {
                Produto p = row.getItem();
                if (p != null) {
                    if (p.getLocalizacao() != null && !p.getLocalizacao().trim().isEmpty()) {
                        abrirMapaComDestaque(p.getLocalizacao());
                    } else {
                        mostrarAlerta(Alert.AlertType.INFORMATION, "Sem Localização", "Este produto não possui localização cadastrada.");
                    }
                }
            });

            contextMenu.getItems().addAll(itemDetalhes, itemMapa);

            row.itemProperty().addListener((observable, oldItem, newItem) -> {
                row.setContextMenu(newItem != null ? contextMenu : null);
            });

            row.setOnMouseClicked(event -> {
                if (event.getClickCount() == 2 && !row.isEmpty()) {
                    abrirModalDetalhes(row.getItem());
                }
            });

            return row;
        });

        tblProdutos.setItems(produtosList);

        // Garante identificadores estáveis para cada coluna da tabela
        colCodigoLoja.setId("colCodigoLoja");
        colNome.setId("colNome");
        colGrupo.setId("colGrupo");
        colPrecoVista.setId("colPrecoVista");
        colPrecoPrazo.setId("colPrecoPrazo");
        colLocalizacao.setId("colLocalizacao");
        colQuantidade.setId("colQuantidade");
        colAcoes.setId("colAcoes");

        // Vincula a tabela à persistência automática no SQLite (ordem e larguras personalizadas)
        com.swstock.util.TablePreferencesHelper.vincular(tblProdutos, "main_produtos", produtoDAO.getDatabaseManager());
    }

    private void configurarBuscaInstantanea() {
        com.swstock.util.DeadKeyHelper.attach(txtSearch);
        buscaInstantaneaPause.setOnFinished(event -> carregarProdutos());
        txtSearch.textProperty().addListener((observable, oldValue, newValue) -> {
            buscaInstantaneaPause.playFromStart();
        });
    }

    @FXML
    private void handleToggleSidebar() {
        boolean visivel = sidebar.isVisible();
        sidebar.setVisible(!visivel);
        sidebar.setManaged(!visivel);
    }

    public void carregarProdutos() {
        try {
            String termo = txtSearch.getText();
            List<Produto> listaBase = produtoDAO.findByFilter(termo, localizacaoFiltroAtiva);
            com.swstock.util.StockThresholdManager tm = com.swstock.util.StockThresholdManager.getInstance();
            int limiteRuim = tm.getLimiteEstoqueRuim();
            int limiteBaixo = tm.getLimiteEstoqueBaixo();
            int limiteBom = tm.getLimiteEstoqueBom();

            if (lblKpiSubDisponivel != null) {
                lblKpiSubDisponivel.setText("Padrão: ≥ " + limiteBom + " un.");
            }
            if (lblKpiSubBaixo != null) {
                int fimLaranja = limiteBom - 1;
                if (fimLaranja > limiteRuim) {
                    int inicio = limiteRuim + 1;
                    lblKpiSubBaixo.setText(inicio == fimLaranja
                            ? "Padrão: " + fimLaranja + " un."
                            : "Padrão: " + inicio + " a " + fimLaranja + " un.");
                } else {
                    lblKpiSubBaixo.setText("Laranja desativado no padrão");
                }
            }
            if (lblKpiSubRuim != null) {
                lblKpiSubRuim.setText(limiteRuim == 0
                        ? "Padrão: 0 un. (ou cor zerada)"
                        : "Padrão: 0 a " + limiteRuim + " un.");
            }

            // Carrega cores e subcategorias em lote (2 consultas rápidas) para avaliar produtos com múltiplas cores por variação
            java.util.Map<Integer, List<com.swstock.model.ProdutoCor>> mapaCores = java.util.Collections.emptyMap();
            java.util.Map<Integer, List<com.swstock.model.ProdutoSubcategoria>> mapaSubs = java.util.Collections.emptyMap();
            try {
                mapaCores = produtoCorDAO.getAllCoresAgrupadas();
            } catch (SQLException ex) {
                LOGGER.log(Level.WARNING, "Aviso ao carregar cores agrupadas para avaliação de estoque.", ex);
            }
            try {
                mapaSubs = produtoSubcategoriaDAO.getAllSubcategoriasAgrupadas();
            } catch (SQLException ex) {
                LOGGER.log(Level.WARNING, "Aviso ao carregar subcategorias agrupadas para avaliação de estoque.", ex);
            }

            // Atualiza os KPIs de resumo avaliando cada produto (e cada cor/variação individualmente quando existir)
            resumosEstoquePorProduto.clear();
            int totalUnidadesBase = 0;
            int disponiveis = 0;
            int baixo = 0;
            int zerado = 0;
            for (Produto p : listaBase) {
                int q = p.getQuantidade() != null ? p.getQuantidade() : 0;
                totalUnidadesBase += q;
                List<com.swstock.model.ProdutoCor> coresProd = p.getId() != null ? mapaCores.get(p.getId()) : null;
                List<com.swstock.model.ProdutoSubcategoria> subsProd = p.getId() != null ? mapaSubs.get(p.getId()) : null;
                com.swstock.util.StockThresholdManager.ResumoEstoqueProduto resumo = tm.avaliarProduto(p, coresProd, subsProd);
                if (p.getId() != null) {
                    resumosEstoquePorProduto.put(p.getId(), resumo);
                }
                switch (resumo.nivelGeral()) {
                    case RUIM -> zerado++;
                    case BAIXO -> baixo++;
                    case BOM -> disponiveis++;
                }
            }
            if (lblKpiTotalUnidades != null) lblKpiTotalUnidades.setText(String.format("%,d un.", totalUnidadesBase).replace(',', '.'));
            if (lblKpiTotalProdutos != null) lblKpiTotalProdutos.setText(String.format("%,d produtos cadastrados", listaBase.size()).replace(',', '.'));
            if (lblKpiDisponiveis != null) lblKpiDisponiveis.setText(String.format("%,d itens", disponiveis).replace(',', '.'));
            if (lblKpiBaixo != null) lblKpiBaixo.setText(String.format("%,d itens", baixo).replace(',', '.'));
            if (lblKpiZerado != null) lblKpiZerado.setText(String.format("%,d itens", zerado).replace(',', '.'));

            // Aplica filtro rápido selecionado nos cards KPI
            List<Produto> listaExibida;
            if ("DISPONIVEL".equals(kpiFiltroAtivo)) {
                listaExibida = listaBase.stream().filter(p -> {
                    var r = p.getId() != null ? resumosEstoquePorProduto.get(p.getId()) : null;
                    return r != null ? r.nivelGeral() == com.swstock.util.StockThresholdManager.NivelEstoque.BOM : tm.isEstoqueBom(p);
                }).toList();
            } else if ("BAIXO".equals(kpiFiltroAtivo)) {
                listaExibida = listaBase.stream().filter(p -> {
                    var r = p.getId() != null ? resumosEstoquePorProduto.get(p.getId()) : null;
                    return r != null ? r.nivelGeral() == com.swstock.util.StockThresholdManager.NivelEstoque.BAIXO : tm.isEstoqueBaixo(p);
                }).toList();
            } else if ("ZERADO".equals(kpiFiltroAtivo)) {
                listaExibida = listaBase.stream().filter(p -> {
                    var r = p.getId() != null ? resumosEstoquePorProduto.get(p.getId()) : null;
                    return r != null ? r.nivelGeral() == com.swstock.util.StockThresholdManager.NivelEstoque.RUIM : tm.isEstoqueRuim(p);
                }).toList();
            } else {
                listaExibida = listaBase;
            }

            produtosList.setAll(listaExibida);

            int totalUnidades = listaExibida.stream()
                    .mapToInt(p -> p.getQuantidade() != null ? p.getQuantidade() : 0)
                    .sum();

            lblTotalItens.setText(String.format("Total: %d produtos cadastrados (%d unidades no total)",
                    listaExibida.size(), totalUnidades));
            lblHeaderStats.setText(String.format(" %d Itens (%d un.)", listaExibida.size(), totalUnidades));
            lblStatus.setText("Banco de Dados SQLite: Sincronizado e Operacional");
            atualizarBadgeFiltro();
        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "Erro ao carregar produtos do banco.", e);
            lblStatus.setText(" Erro ao consultar o banco de dados.");
        }
    }

    @FXML
    private void handleKpiFiltroTodos() {
        aplicarFiltroKpi("TODOS");
    }

    @FXML
    private void handleKpiFiltroDisponivel() {
        aplicarFiltroKpi("DISPONIVEL".equals(kpiFiltroAtivo) ? "TODOS" : "DISPONIVEL");
    }

    @FXML
    private void handleKpiFiltroBaixo() {
        aplicarFiltroKpi("BAIXO".equals(kpiFiltroAtivo) ? "TODOS" : "BAIXO");
    }

    @FXML
    private void handleKpiFiltroZerado() {
        aplicarFiltroKpi("ZERADO".equals(kpiFiltroAtivo) ? "TODOS" : "ZERADO");
    }

    private void aplicarFiltroKpi(String filtro) {
        this.kpiFiltroAtivo = filtro != null ? filtro : "TODOS";
        atualizarEstiloKpiCards();
        carregarProdutos();
    }

    private void atualizarEstiloKpiCards() {
        definirSelecaoKpiCard(kpiCardDisponivel, "DISPONIVEL".equals(kpiFiltroAtivo));
        definirSelecaoKpiCard(kpiCardBaixo, "BAIXO".equals(kpiFiltroAtivo));
        definirSelecaoKpiCard(kpiCardZerado, "ZERADO".equals(kpiFiltroAtivo));
    }

    private void definirSelecaoKpiCard(VBox card, boolean selecionado) {
        if (card == null) return;
        card.getStyleClass().removeAll("kpi-card", "kpi-card-selected");
        card.getStyleClass().add(selecionado ? "kpi-card-selected" : "kpi-card");
    }

    private void atualizarBadgeFiltro() {
        if (lblFiltroAtivo == null || btnLimparFiltro == null) return;
        boolean temLoc = localizacaoFiltroAtiva != null && !localizacaoFiltroAtiva.trim().isEmpty();
        boolean temKpi = kpiFiltroAtivo != null && !"TODOS".equals(kpiFiltroAtivo);
        if (temLoc || temKpi) {
            StringBuilder sb = new StringBuilder("Filtrado: ");
            if (temLoc) sb.append(localizacaoFiltroAtiva.toUpperCase());
            if (temLoc && temKpi) sb.append(" • ");
            if (temKpi) {
                switch (kpiFiltroAtivo) {
                    case "DISPONIVEL" -> sb.append("Estoque Bom (Verde)");
                    case "BAIXO" -> sb.append("Estoque Baixo (Laranja)");
                    case "ZERADO" -> sb.append("Estoque Ruim / Sem Estoque (Vermelho)");
                    default -> {}
                }
            }
            lblFiltroAtivo.setText(sb.toString());
            btnLimparFiltro.setVisible(true);
            btnLimparFiltro.setManaged(true);
        } else {
            lblFiltroAtivo.setText("Exibindo: Todos os itens");
            btnLimparFiltro.setVisible(false);
            btnLimparFiltro.setManaged(false);
        }
    }

    @FXML
    private void handleAbrirMapa2D() {
        abrirMapaComDestaque(null);
    }

    public void abrirMapaComDestaque(String localizacao) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/swstock/view/Map2DView.fxml"));
            Parent root = loader.load();

            Map2DController controller = loader.getController();
            Stage stage = new Stage();
            com.swstock.MainApp.applyAppIcon(stage);
            stage.setTitle("SWStock - Planta Baixa do Depósito (Mapa 2D)");
            stage.initModality(Modality.APPLICATION_MODAL);
            stage.initOwner(rootPane.getScene().getWindow());
            stage.setScene(new Scene(root));

            controller.setDialogStage(stage);
            controller.setProdutoDAO(produtoDAO);
            controller.setOnLocationSelectedCallback(this::aplicarFiltroLocalizacao);
            controller.carregarMapa();

            if (localizacao != null && !localizacao.trim().isEmpty()) {
                controller.destacarLocalizacao(localizacao.trim());
            }

            stage.setMaximized(true);
            stage.show();
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Erro ao abrir tela do Mapa 2D.", e);
            mostrarAlerta(Alert.AlertType.ERROR, "Erro", "Não foi possível carregar o Mapa 2D: " + e.getMessage());
        }
    }

    @FXML
    private void handleAbrirHistoricoGeral() {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/swstock/view/GlobalStockHistoryView.fxml"));
            Parent root = loader.load();

            GlobalStockHistoryController controller = loader.getController();
            Stage stage = new Stage();
            com.swstock.MainApp.applyAppIcon(stage);
            stage.setTitle("SWStock - Calendário & Extrato Geral de Movimentações");
            stage.initModality(Modality.APPLICATION_MODAL);
            stage.initOwner(rootPane.getScene().getWindow());
            stage.setScene(new Scene(root));

            controller.setDialogStage(stage);
            controller.setProdutoDAO(produtoDAO);
            controller.setOnAbrirProdutoDetalhesCallback(this::abrirModalDetalhes);
            controller.carregarDados();

            stage.setMaximized(true);
            stage.show();
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Erro ao abrir histórico global de estoque.", e);
            mostrarAlerta(Alert.AlertType.ERROR, "Erro", "Não foi possível carregar o histórico geral: " + e.getMessage());
        }
    }

    @FXML
    private void handleAbrirHistoricoGeralBases() {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/swstock/view/BasesHistoryView.fxml"));
            Parent root = loader.load();

            BasesHistoryController controller = loader.getController();
            Stage stage = new Stage();
            com.swstock.MainApp.applyAppIcon(stage);
            stage.setTitle("SWStock - Histórico Geral de Bases de Tintas");
            stage.initModality(Modality.APPLICATION_MODAL);
            stage.initOwner(rootPane.getScene().getWindow());
            stage.setScene(new Scene(root));

            controller.setStage(stage);

            stage.setMaximized(true);
            stage.show();
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Erro ao abrir histórico geral de bases.", e);
            mostrarAlerta(Alert.AlertType.ERROR, "Erro", "Não foi possível carregar o histórico de bases: " + e.getMessage());
        }
    }

    @FXML
    private void handleToggleMenuBases() {
        if (boxSubmenuBases != null) {
            boolean isVisible = boxSubmenuBases.isVisible();
            boxSubmenuBases.setVisible(!isVisible);
            boxSubmenuBases.setManaged(!isVisible);
            if (btnBases != null) {
                btnBases.setText(!isVisible ? "Bases  ▲" : "Bases  ▼");
            }
        }
    }

    @FXML
    private void handleAbrirBasesAutomotivas() {
        abrirTelaBases("AUTOMOTIVA");
    }

    @FXML
    private void handleAbrirBasesPrediais() {
        abrirTelaBases("PREDIAL");
    }

    private void abrirTelaBases(String tipoInicial) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/swstock/view/BasesView.fxml"));
            Parent root = loader.load();

            BasesController controller = loader.getController();
            Stage stage = new Stage();
            com.swstock.MainApp.applyAppIcon(stage);
            String titulo = "SWStock - Gestão de Bases de Tintas (" + ("AUTOMOTIVA".equalsIgnoreCase(tipoInicial) ? "Bases Automotivas" : "Bases Prediais") + ")";
            stage.setTitle(titulo);
            stage.initModality(Modality.APPLICATION_MODAL);
            stage.initOwner(rootPane.getScene().getWindow());
            stage.setScene(new Scene(root));

            controller.setStage(stage);
            controller.setBaseDAO(new com.swstock.database.BaseDAO(produtoDAO != null ? produtoDAO.getDatabaseManager() : com.swstock.database.DatabaseManager.getInstance()));
            if (tipoInicial != null) {
                controller.selecionarTipo(tipoInicial);
            }

            stage.setMaximized(true);
            stage.show();
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Erro ao abrir tela de bases.", e);
            mostrarAlerta(Alert.AlertType.ERROR, "Erro", "Não foi possível carregar o módulo de bases: " + e.getMessage());
        }
    }

    @FXML
    private void handleAbrirLevantamentoEstoque() {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/swstock/view/StockInventoryModal.fxml"));
            Parent root = loader.load();

            StockInventoryController controller = loader.getController();
            Stage stage = new Stage();
            com.swstock.MainApp.applyAppIcon(stage);
            stage.setTitle("SWStock - Levantamento de Estoque & Ficha de Pedido");
            stage.initModality(Modality.APPLICATION_MODAL);
            stage.initOwner(rootPane.getScene().getWindow());
            stage.setScene(new Scene(root));

            controller.setDialogStage(stage);
            controller.setProdutoDAO(produtoDAO);
            controller.setProdutoCorDAO(new com.swstock.database.ProdutoCorDAO(produtoDAO.getDatabaseManager()));
            controller.setProdutoSubcategoriaDAO(new com.swstock.database.ProdutoSubcategoriaDAO(produtoDAO.getDatabaseManager()));
            controller.carregarDadosIniciais();

            stage.setMaximized(true);
            stage.show();
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Erro ao abrir tela de levantamento de estoque.", e);
            mostrarAlerta(Alert.AlertType.ERROR, "Erro", "Não foi possível abrir o módulo de levantamento de estoque: " + e.getMessage());
        }
    }

    @FXML
    private void handleAbrirLevantamentoBases() {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/swstock/view/BasesInventoryModal.fxml"));
            Parent root = loader.load();

            BasesInventoryController controller = loader.getController();
            Stage stage = new Stage();
            com.swstock.MainApp.applyAppIcon(stage);
            stage.setTitle("SWStock - Levantamento de Bases & Ficha de Pedido");
            stage.initModality(Modality.APPLICATION_MODAL);
            stage.initOwner(rootPane.getScene().getWindow());
            stage.setScene(new Scene(root));

            controller.setDialogStage(stage);
            controller.setBaseDAO(new com.swstock.database.BaseDAO(produtoDAO.getDatabaseManager()));
            controller.carregarDadosIniciais();

            stage.setMaximized(true);
            stage.show();
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Erro ao abrir tela de levantamento de bases.", e);
            mostrarAlerta(Alert.AlertType.ERROR, "Erro", "Não foi possível abrir o módulo de levantamento de bases: " + e.getMessage());
        }
    }

    @FXML
    private void handleAbrirConfiguracoes() {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/swstock/view/ConfiguracoesView.fxml"));
            Parent root = loader.load();

            ConfiguracoesController controller = loader.getController();
            Stage stage = new Stage();
            com.swstock.MainApp.applyAppIcon(stage);
            stage.setTitle("SWStock - Configurações & Gestão Financeira de Estoque");
            stage.initModality(Modality.APPLICATION_MODAL);
            stage.initOwner(rootPane.getScene().getWindow());
            stage.setScene(new Scene(root));

            controller.setStage(stage);
            controller.setProdutoDAO(produtoDAO);
            controller.setProdutoCorDAO(new com.swstock.database.ProdutoCorDAO(produtoDAO.getDatabaseManager()));
            controller.carregarDados();

            stage.setMaximized(true);
            stage.show();
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Erro ao abrir painel de configurações.", e);
            mostrarAlerta(Alert.AlertType.ERROR, "Erro", "Não foi possível abrir o módulo de configurações: " + e.getMessage());
        }
    }

    @FXML
    private void handleAbrirFuncionarios() {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/swstock/view/FuncionariosView.fxml"));
            Parent root = loader.load();

            FuncionariosController controller = loader.getController();
            Stage stage = new Stage();
            com.swstock.MainApp.applyAppIcon(stage);
            stage.setTitle("SWStock - Gestão de Funcionários");
            stage.initModality(Modality.APPLICATION_MODAL);
            stage.initOwner(rootPane.getScene().getWindow());
            stage.setScene(new Scene(root));

            controller.setDialogStage(stage);
            controller.setFuncionarioDAO(new com.swstock.database.FuncionarioDAO());

            stage.show();
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Erro ao abrir tela de gestão de funcionários.", e);
            mostrarAlerta(Alert.AlertType.ERROR, "Erro", "Não foi possível abrir o módulo de funcionários: " + e.getMessage());
        }
    }

    public void aplicarFiltroLocalizacao(String localizacao) {
        this.localizacaoFiltroAtiva = localizacao;
        atualizarBadgeFiltro();
        carregarProdutos();
    }

    @FXML
    private void handleLimparFiltro() {
        this.localizacaoFiltroAtiva = null;
        this.kpiFiltroAtivo = "TODOS";
        atualizarEstiloKpiCards();
        atualizarBadgeFiltro();
        carregarProdutos();
    }

    @FXML
    private void handleNovoProduto() {
        abrirModalDetalhes(null);
    }

    @FXML
    private void handleRecarregar() {
        carregarProdutos();
    }

    private void abrirModalDetalhes(Produto produto) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/swstock/view/ProductDetailModal.fxml"));
            Parent root = loader.load();

            ProductDetailController controller = loader.getController();
            Stage stage = new Stage();
            com.swstock.MainApp.applyAppIcon(stage);
            stage.setTitle(produto == null ? "SWStock - Novo Produto" : "SWStock - Detalhes do Produto: " + produto.getNome());
            stage.initModality(Modality.WINDOW_MODAL);
            javafx.stage.Window owner = rootPane.getScene().getWindow();
            stage.initOwner(owner);

            // Dimensiona o modal para preencher a área útil do monitor sem usar setMaximized(true),
            // evitando conflitos de foco/Z-order no Windows com janelas modais maximizadas.
            javafx.geometry.Rectangle2D screenBounds = resolverLimitesTelaAtual(owner);
            double targetW = Math.max(920, screenBounds.getWidth());
            double targetH = Math.max(680, screenBounds.getHeight());
            Scene scene = new Scene(root, targetW, targetH);
            stage.setScene(scene);
            stage.setMinWidth(920);
            stage.setMinHeight(680);
            stage.setX(screenBounds.getMinX());
            stage.setY(screenBounds.getMinY());
            stage.setWidth(targetW);
            stage.setHeight(targetH);

            stage.showingProperty().addListener((obs, oldV, newV) ->
                    com.swstock.Launcher.logDiagnostico("ProductDetailModal showing=" + newV));
            stage.iconifiedProperty().addListener((obs, oldV, newV) ->
                    com.swstock.Launcher.logDiagnostico("ProductDetailModal iconified=" + newV));

            controller.setDialogStage(stage);
            controller.setProdutoDAO(produtoDAO);
            controller.setOnUpdateCallback(this::carregarProdutos);
            controller.setOnOpenMapCallback(loc -> abrirMapaComDestaque(loc));
            controller.setProduto(produto);

            com.swstock.Launcher.logDiagnostico("Abrindo ProductDetailModal: "
                    + (produto != null ? produto.getCodigoLoja() + " - " + produto.getNome() : "Novo Produto"));
            stage.show();
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Erro ao abrir modal de detalhes.", e);
            mostrarAlerta(Alert.AlertType.ERROR, "Erro", "Não foi possível abrir os detalhes do produto: " + e.getMessage());
        }
    }

    private javafx.geometry.Rectangle2D resolverLimitesTelaAtual(javafx.stage.Window owner) {
        try {
            if (owner != null && !Double.isNaN(owner.getX()) && !Double.isNaN(owner.getY())) {
                double cx = owner.getX() + Math.max(1.0, owner.getWidth()) / 2.0;
                double cy = owner.getY() + Math.max(1.0, owner.getHeight()) / 2.0;
                var screens = javafx.stage.Screen.getScreensForRectangle(cx, cy, 1, 1);
                if (screens != null && !screens.isEmpty()) {
                    return screens.get(0).getVisualBounds();
                }
            }
        } catch (Exception ignored) {
        }
        return javafx.stage.Screen.getPrimary().getVisualBounds();
    }

    @FXML
    private void handleImportarXml() {
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("Importar XML de Produtos (SWStock)");
        fileChooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Arquivos XML (*.xml)", "*.xml"));

        File sampleDir = new File(System.getProperty("user.dir"), "sample_data");
        if (sampleDir.exists() && sampleDir.isDirectory()) {
            fileChooser.setInitialDirectory(sampleDir);
        } else {
            File mediaDir = new File("/media");
            if (mediaDir.exists() && mediaDir.isDirectory()) {
                fileChooser.setInitialDirectory(mediaDir);
            } else {
                fileChooser.setInitialDirectory(new File(System.getProperty("user.home")));
            }
        }

        File selectedFile = fileChooser.showOpenDialog(rootPane.getScene().getWindow());
        if (selectedFile != null) {
            try {
                XmlService.ImportResult result = xmlService.importarProdutos(selectedFile);
                carregarProdutos();

                StringBuilder msg = new StringBuilder();
                msg.append("Sincronização / Restauração Inteligente Concluída com Sucesso!\n\n");
                msg.append("Resumo da Operação:\n");
                msg.append(String.format("• Total de itens lidos do XML: %d\n", result.totalLidos()));
                msg.append(String.format("• Produtos já existentes atualizados: %d\n", result.atualizadosPreservados()));
                msg.append(String.format("• Novos produtos cadastrados no catálogo: %d\n", result.novosInseridos()));
                msg.append(String.format("• Preços reajustados: %d\n", result.precosAlterados()));
                msg.append(String.format("• Nomes alterados no catálogo: %d\n", result.nomesAlterados()));
                if (result.coresProcessadas() > 0) {
                    msg.append(String.format("• Variações de cores restauradas/sincronizadas: %d\n", result.coresProcessadas()));
                }
                if (result.subcategoriasProcessadas() > 0) {
                    msg.append(String.format("• Subcategorias restauradas/sincronizadas: %d\n", result.subcategoriasProcessadas()));
                }
                if (result.movimentacoesHistoricoRestauradas() > 0) {
                    msg.append(String.format("• Movimentações do histórico restauradas: %d\n", result.movimentacoesHistoricoRestauradas()));
                }
                if (result.funcionariosProcessados() > 0) {
                    msg.append(String.format("• Funcionários sincronizados: %d\n", result.funcionariosProcessados()));
                }
                if (result.basesProcessadas() > 0) {
                    msg.append(String.format("• Bases de tintas restauradas/sincronizadas: %d\n", result.basesProcessadas()));
                }
                if (result.movimentacoesBasesRestauradas() > 0) {
                    msg.append(String.format("• Movimentações de bases restauradas: %d\n", result.movimentacoesBasesRestauradas()));
                }
                msg.append(String.format("• Itens do estoque mantidos (não presentes no XML): %d\n\n", result.itensMantidosNoBancoNaoPresentesNoXml()));
                msg.append("PROTEÇÃO DE ESTOQUE:\n");
                msg.append("100% das quantidades físicas de estoque e posições de estantes foram congeladas e preservadas com segurança.");

                if (!result.erros().isEmpty()) {
                    msg.append("\n\nOcorrências/Avisos:\n").append(String.join("\n", result.erros()));
                }

                mostrarAlerta(Alert.AlertType.INFORMATION, "Sincronização de XML Concluída", msg.toString());
            } catch (Exception e) {
                LOGGER.log(Level.SEVERE, "Erro ao importar XML.", e);
                mostrarAlerta(Alert.AlertType.ERROR, "Erro de Importação",
                        "Falha ao ler o arquivo XML: " + e.getMessage());
            }
        }
    }

    @FXML
    private void handleExportarXml() {
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("Exportar Estoque para XML");
        fileChooser.setInitialFileName("estoque_swstock_" + System.currentTimeMillis() + ".xml");
        fileChooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Arquivos XML (*.xml)", "*.xml"));
        fileChooser.setInitialDirectory(new File(System.getProperty("user.home")));

        File destino = fileChooser.showSaveDialog(rootPane.getScene().getWindow());
        if (destino != null) {
            try {
                xmlService.exportarProdutos(destino);
                mostrarAlerta(Alert.AlertType.INFORMATION, "Exportação Concluída",
                        "Arquivo XML gerado com sucesso em:\n" + destino.getAbsolutePath());
            } catch (Exception e) {
                LOGGER.log(Level.SEVERE, "Erro ao exportar XML.", e);
                mostrarAlerta(Alert.AlertType.ERROR, "Erro de Importação",
                        "Falha ao salvar o arquivo XML: " + e.getMessage());
            }
        }
    }

    @FXML
    private void handleSair() {
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.setTitle("Encerrar SWStock");
        confirm.setHeaderText("Deseja realmente sair do sistema?");
        confirm.setContentText("A conexão com o banco SQLite será encerrada com segurança.");

        Optional<ButtonType> result = confirm.showAndWait();
        if (result.isPresent() && result.get() == ButtonType.OK) {
            LOGGER.info("Encerramento solicitado pelo usuário. Fechando SQLite...");
            DatabaseManager.getInstance().close();
            Platform.exit();
            System.exit(0);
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
