package com.swstock.util;

import com.swstock.MainApp;
import com.swstock.database.ConfiguracaoDAO;
import javafx.application.Platform;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.stage.WindowEvent;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Gerenciador centralizado do limite de cores de quantidade em estoque (Verde / Laranja / Vermelho).
 * Persiste no SQLite via {@link ConfiguracaoDAO} a quantidade em que o estoque passa de verde (regular)
 * para laranja (pouco estoque / atenção), mantendo 0 unidades sempre em vermelho (sem estoque).
 */
public class StockThresholdManager {

    private static final Logger LOGGER = Logger.getLogger(StockThresholdManager.class.getName());

    public static final String CONFIG_KEY_LIMITE_ESTOQUE_BAIXO = "estoque_limite_baixo";
    public static final int DEFAULT_LIMITE_ESTOQUE_BAIXO = 5;
    private static final int MAX_LIMITE = 999_999;

    private static final StockThresholdManager INSTANCE = new StockThresholdManager();

    private ConfiguracaoDAO configuracaoDAO;
    private volatile int cachedLimite = DEFAULT_LIMITE_ESTOQUE_BAIXO;
    private volatile boolean carregadoDoBanco = false;
    private final IntegerProperty limiteProperty = new SimpleIntegerProperty(DEFAULT_LIMITE_ESTOQUE_BAIXO);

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
     * Recarrega do SQLite o limite configurado para estoque baixo (laranja).
     */
    public synchronized void recarregarDoBanco() {
        int valor = DEFAULT_LIMITE_ESTOQUE_BAIXO;
        try {
            String raw = getConfiguracaoDAO().getValor(CONFIG_KEY_LIMITE_ESTOQUE_BAIXO, null);
            if (raw != null && !raw.trim().isEmpty()) {
                valor = sanitizarLimite(Integer.parseInt(raw.trim()));
            }
        } catch (Exception e) {
            LOGGER.log(Level.FINE, "Usando limite padrão de estoque baixo (" + DEFAULT_LIMITE_ESTOQUE_BAIXO + ").", e);
        }
        this.cachedLimite = valor;
        this.carregadoDoBanco = true;
        atualizarPropertyNaFxThread(valor);
    }

    private void ensureLoaded() {
        if (!carregadoDoBanco) {
            recarregarDoBanco();
        }
    }

    /**
     * Retorna a quantidade máxima considerada "pouco estoque" (laranja).
     * Ex.: se retornar 5, quantidades de 1 a 5 ficam laranjas, acima de 5 ficam verdes e 0 fica vermelho.
     */
    public int getLimiteEstoqueBaixo() {
        ensureLoaded();
        return cachedLimite;
    }

    /**
     * Salva um novo limite no SQLite e notifica todas as telas ouvintes.
     */
    public synchronized void setLimiteEstoqueBaixo(int novoLimite) {
        int sanitizado = sanitizarLimite(novoLimite);
        getConfiguracaoDAO().setValor(CONFIG_KEY_LIMITE_ESTOQUE_BAIXO, String.valueOf(sanitizado));
        this.cachedLimite = sanitizado;
        this.carregadoDoBanco = true;
        atualizarPropertyNaFxThread(sanitizado);
    }

    public IntegerProperty limiteEstoqueBaixoProperty() {
        ensureLoaded();
        return limiteProperty;
    }

    public static int sanitizarLimite(int valor) {
        if (valor < 0) return 0;
        if (valor > MAX_LIMITE) return MAX_LIMITE;
        return valor;
    }

    /**
     * Retorna a classe CSS do badge conforme a quantidade e o limite configurado.
     */
    public String getBadgeStyleClass(int quantidade) {
        return getBadgeStyleClassParaLimite(quantidade, getLimiteEstoqueBaixo());
    }

    public static String getBadgeStyleClassParaLimite(int quantidade, int limiteBaixo) {
        if (quantidade <= 0) {
            return "badge-stock-empty";
        }
        if (limiteBaixo > 0 && quantidade <= limiteBaixo) {
            return "badge-stock-low";
        }
        return "badge-stock-ok";
    }

    /**
     * Retorna a cor hexadecimal do texto para tabelas que exibem apenas texto colorido.
     */
    public String getCorTextoEstoque(int quantidade) {
        if (quantidade <= 0) {
            return "#DC2626";
        }
        int lim = getLimiteEstoqueBaixo();
        if (lim > 0 && quantidade <= lim) {
            return "#C2410C";
        }
        return "#16A34A";
    }

    /**
     * Retorna o rótulo textual de status da quantidade.
     */
    public String getStatusTexto(int quantidade) {
        if (quantidade <= 0) {
            return "SEM ESTOQUE";
        }
        int lim = getLimiteEstoqueBaixo();
        if (lim > 0 && quantidade <= lim) {
            return "POUCO ESTOQUE";
        }
        return "EM ESTOQUE";
    }

    public boolean isEstoqueDisponivelRegular(int quantidade) {
        int lim = Math.max(0, getLimiteEstoqueBaixo());
        return quantidade > lim;
    }

    public boolean isEstoqueBaixo(int quantidade) {
        int lim = getLimiteEstoqueBaixo();
        return lim > 0 && quantidade >= 1 && quantidade <= lim;
    }

    private void atualizarPropertyNaFxThread(int valor) {
        try {
            if (Platform.isFxApplicationThread()) {
                limiteProperty.set(valor);
            } else {
                Platform.runLater(() -> limiteProperty.set(valor));
            }
        } catch (IllegalStateException ignored) {
            // Toolkit JavaFX não inicializado (ex.: testes unitários puros)
            limiteProperty.set(valor);
        }
    }

    /**
     * Abre o modal executivo para definir a quantidade em que o estoque passa de verde para laranja.
     */
    public void abrirModalConfiguracao(Window owner, Runnable onSalvoCallback) {
        int limiteAtual = getLimiteEstoqueBaixo();

        Stage stage = new Stage();
        MainApp.applyAppIcon(stage);
        stage.setTitle("SWStock - Configurar Cores de Estoque");
        stage.initModality(Modality.WINDOW_MODAL);
        if (owner != null) {
            stage.initOwner(owner);
        }
        stage.setResizable(false);

        VBox root = new VBox(0);
        root.getStyleClass().add("base-modal-root");
        root.setPrefWidth(520);

        // Cabeçalho executivo
        HBox header = new HBox(14);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("base-modal-header");

        StackPane iconBadge = new StackPane();
        iconBadge.getStyleClass().add("switch-operator-icon-badge");
        SVGPath svgIcon = new SVGPath();
        svgIcon.setContent("M12 3c-4.97 0-9 4.03-9 9s4.03 9 9 9c.83 0 1.5-.67 1.5-1.5 0-.39-.15-.74-.39-1.01-.23-.26-.38-.61-.38-.99 0-.83.67-1.5 1.5-1.5H16c2.76 0 5-2.24 5-5 0-4.42-4.03-8-9-8zm-5.5 9c-.83 0-1.5-.67-1.5-1.5S5.67 9 6.5 9 8 9.67 8 10.5 7.33 12 6.5 12zm3-4C8.67 8 8 7.33 8 6.5S8.67 5 9.5 5s1.5.67 1.5 1.5S10.33 8 9.5 8zm5 0c-.83 0-1.5-.67-1.5-1.5S13.67 5 14.5 5s1.5.67 1.5 1.5S15.33 8 14.5 8zm3 4c-.83 0-1.5-.67-1.5-1.5S16.67 9 17.5 9s1.5.67 1.5 1.5-.67 1.5-1.5 1.5z");
        svgIcon.setFill(javafx.scene.paint.Color.WHITE);
        svgIcon.setScaleX(0.88);
        svgIcon.setScaleY(0.88);
        iconBadge.getChildren().add(new Group(svgIcon));

        VBox headerText = new VBox(3);
        headerText.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(headerText, Priority.ALWAYS);
        Label lblTitulo = new Label("Cores de Quantidade do Estoque");
        lblTitulo.getStyleClass().add("switch-operator-title");
        Label lblSub = new Label("Defina a quantidade mínima em que a cor passa de verde para laranja (pouco estoque).");
        lblSub.getStyleClass().add("switch-operator-subtitle");
        lblSub.setWrapText(true);
        headerText.getChildren().addAll(lblTitulo, lblSub);

        header.getChildren().addAll(iconBadge, headerText);

        // Corpo
        VBox body = new VBox(16);
        body.setPadding(new Insets(22, 26, 22, 26));

        VBox inputCard = new VBox(10);
        inputCard.getStyleClass().add("base-stock-card");

        Label lblCampo = new Label("PASSAR DE VERDE PARA LARANJA A PARTIR DE (UNIDADES):");
        lblCampo.getStyleClass().add("login-field-label");

        Button btnMenos = new Button("−");
        btnMenos.getStyleClass().add("stepper-btn-minus");

        TextField txtLimite = new TextField(String.valueOf(limiteAtual));
        txtLimite.getStyleClass().add("modal-qty-field");
        txtLimite.setTextFormatter(new TextFormatter<>(change ->
                change.getControlNewText().matches("\\d{0,6}") ? change : null));

        Button btnMais = new Button("+");
        btnMais.getStyleClass().add("stepper-btn-plus");

        Label lblUnidades = new Label("unidades ou menos = Laranja (Pouco Estoque)");
        lblUnidades.setStyle("-fx-text-fill: #475569; -fx-font-size: 12.5px; -fx-font-weight: bold;");

        HBox stepperRow = new HBox(10, btnMenos, txtLimite, btnMais, lblUnidades);
        stepperRow.setAlignment(Pos.CENTER_LEFT);
        inputCard.getChildren().addAll(lblCampo, stepperRow);

        // Pré-visualização ao vivo das 3 faixas de cor
        VBox previewBox = new VBox(9);
        previewBox.setStyle("-fx-background-color: #FFFFFF; -fx-border-color: #E2E8F0; -fx-border-radius: 10px; -fx-background-radius: 10px; -fx-padding: 14px 16px;");

        Label lblPreviewTitle = new Label("PRÉVIA DAS CORES NO ESTOQUE E NAS BASES");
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

        Label lblDescVermelho = new Label("Sem Estoque (Zerado): 0 un.");
        lblDescVermelho.setStyle("-fx-font-size: 12.5px; -fx-text-fill: #1E293B; -fx-font-weight: bold;");
        Label badgeVermelho = new Label("0 un.");
        badgeVermelho.getStyleClass().add("badge-stock-empty");
        Region sp3 = new Region();
        HBox.setHgrow(sp3, Priority.ALWAYS);
        HBox rowVermelho = new HBox(10, lblDescVermelho, sp3, badgeVermelho);
        rowVermelho.setAlignment(Pos.CENTER_LEFT);

        previewBox.getChildren().addAll(lblPreviewTitle, rowVerde, rowLaranja, rowVermelho);

        Runnable atualizarPreview = () -> {
            int val = parseTextoLimite(txtLimite.getText());
            if (val > 0) {
                lblDescVerde.setText("Verde (Estoque Bom): " + (val + 1) + " un. ou mais");
                badgeVerde.setText((val + 1) + " un.");
                lblDescLaranja.setText("Laranja (Pouco Estoque): de 1 até " + val + " un.");
                badgeLaranja.setText(val + " un.");
                rowLaranja.setOpacity(1.0);
            } else {
                lblDescVerde.setText("Verde (Estoque Bom): 1 un. ou mais");
                badgeVerde.setText("1 un.");
                lblDescLaranja.setText("Laranja (Pouco Estoque): desativado (limite 0)");
                badgeLaranja.setText("—");
                rowLaranja.setOpacity(0.55);
            }
        };

        txtLimite.textProperty().addListener((obs, o, n) -> atualizarPreview.run());
        btnMenos.setOnAction(e -> {
            int atual = parseTextoLimite(txtLimite.getText());
            if (atual > 0) {
                txtLimite.setText(String.valueOf(atual - 1));
            }
        });
        btnMais.setOnAction(e -> {
            int atual = parseTextoLimite(txtLimite.getText());
            txtLimite.setText(String.valueOf(sanitizarLimite(atual + 1)));
        });
        atualizarPreview.run();

        // Rodapé
        HBox footer = new HBox(10);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.getStyleClass().add("base-modal-footer");

        Button btnPadrao = new Button("Padrão (5 un.)");
        btnPadrao.getStyleClass().add("btn-mini-slate");
        btnPadrao.setOnAction(e -> txtLimite.setText(String.valueOf(DEFAULT_LIMITE_ESTOQUE_BAIXO)));

        Region spacerFooter = new Region();
        HBox.setHgrow(spacerFooter, Priority.ALWAYS);

        Button btnCancelar = new Button("Cancelar");
        btnCancelar.getStyleClass().add("switch-btn-cancel");
        btnCancelar.setOnAction(e -> stage.close());

        Button btnSalvar = new Button("Salvar Cores");
        btnSalvar.getStyleClass().add("switch-btn-confirm");
        btnSalvar.setDefaultButton(true);
        SVGPath checkIcon = new SVGPath();
        checkIcon.setContent("M9 16.17L4.83 12l-1.42 1.41L9 19 21 7l-1.41-1.41z");
        checkIcon.setFill(javafx.scene.paint.Color.WHITE);
        checkIcon.setScaleX(0.72);
        checkIcon.setScaleY(0.72);
        btnSalvar.setGraphic(new Group(checkIcon));
        btnSalvar.setGraphicTextGap(8);
        btnSalvar.setOnAction(e -> {
            int novoLimite = parseTextoLimite(txtLimite.getText());
            setLimiteEstoqueBaixo(novoLimite);
            stage.close();
            if (onSalvoCallback != null) {
                onSalvoCallback.run();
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
            txtLimite.requestFocus();
            txtLimite.selectAll();
        }));

        stage.showAndWait();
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
