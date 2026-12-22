package com.swstock.util;

import com.swstock.MainApp;
import com.swstock.database.DatabaseManager;
import com.swstock.database.FuncionarioDAO;
import com.swstock.model.Funcionario;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.FlowPane;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Utilitário central para diálogos e confirmação de responsável em operações de salvamento e alteração.
 */
public class DialogHelper {

    /**
     * Retorna a lista padronizada de operadores ("Nome (Número)") para botões rápidos de 1 clique.
     */
    public static List<String> listarOperadoresFormatados(FuncionarioDAO funcionarioDAO) {
        List<String> operadores = new ArrayList<>();
        try {
            FuncionarioDAO dao = funcionarioDAO != null ? funcionarioDAO : new FuncionarioDAO();
            for (Funcionario f : dao.findAll()) {
                if (f.getNome() != null && !f.getNome().trim().isEmpty()) {
                    String label = f.getNome().trim();
                    if (f.getNumero() != null && !f.getNumero().trim().isEmpty()) {
                        label += " (" + f.getNumero().trim() + ")";
                    }
                    operadores.add(label);
                }
            }
        } catch (Exception ignored) {
        }
        if (operadores.isEmpty()) {
            operadores.add("Administrador");
        }
        return operadores;
    }

    /**
     * Exibe um modal executivo com botões rápidos de 1 clique posicionados logo acima do botão de confirmação,
     * bloqueando o botão até que um responsável seja selecionado.
     */
    public static Optional<String> solicitarResponsavelComBotoesRapidos(
            Window owner,
            String titulo,
            String subtitulo,
            String textoBotaoConfirmar,
            DatabaseManager dbManager) {

        Stage stage = new Stage();
        MainApp.applyAppIcon(stage);
        stage.setTitle(titulo != null ? titulo : "SWStock - Confirmar Responsável");
        stage.initModality(Modality.WINDOW_MODAL);
        if (owner != null) {
            stage.initOwner(owner);
        }
        stage.setResizable(false);

        VBox root = new VBox(0);
        root.getStyleClass().add("base-modal-root");
        root.setPrefWidth(520);

        HBox header = new HBox(14);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("base-modal-header");

        StackPane iconBadge = new StackPane();
        iconBadge.getStyleClass().add("switch-operator-icon-badge");
        SVGPath svgIcon = new SVGPath();
        svgIcon.setContent("M12 12c2.21 0 4-1.79 4-4s-1.79-4-4-4-4 1.79-4 4 1.79 4 4 4zm0 2c-2.67 0-8 1.34-8 4v2h16v-2c0-2.66-5.33-4-8-4z");
        svgIcon.setFill(Color.WHITE);
        svgIcon.setScaleX(0.88);
        svgIcon.setScaleY(0.88);
        iconBadge.getChildren().add(new Group(svgIcon));

        VBox headerTexts = new VBox(3);
        headerTexts.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(headerTexts, Priority.ALWAYS);
        Label lblTitulo = new Label(titulo != null ? titulo : "Identificação do Responsável");
        lblTitulo.getStyleClass().add("switch-operator-title");
        Label lblSub = new Label(subtitulo != null ? subtitulo : "Selecione quem realizou a alteração para confirmar.");
        lblSub.getStyleClass().add("switch-operator-subtitle");
        lblSub.setWrapText(true);
        headerTexts.getChildren().addAll(lblTitulo, lblSub);
        header.getChildren().addAll(iconBadge, headerTexts);

        VBox body = new VBox(14);
        body.setPadding(new Insets(20, 24, 20, 24));

        AtomicReference<String> selecionadoRef = new AtomicReference<>(null);
        AtomicReference<String> confirmadoRef = new AtomicReference<>(null);

        VBox boxQuick = new VBox(8);
        boxQuick.setAlignment(Pos.CENTER_RIGHT);
        boxQuick.getStyleClass().add("quick-operator-strip-pending");

        HBox topLabelRow = new HBox(8);
        topLabelRow.setAlignment(Pos.CENTER_RIGHT);
        Label lblQuem = new Label("QUEM REALIZOU A ALTERAÇÃO? *");
        lblQuem.getStyleClass().add("login-field-label");
        Label lblStatus = new Label("Selecione um nome abaixo");
        lblStatus.getStyleClass().add("operator-lock-pill-pending");
        topLabelRow.getChildren().addAll(lblQuem, lblStatus);

        FlowPane flow = new FlowPane(8, 6);
        flow.setAlignment(Pos.CENTER_RIGHT);

        ToggleGroup group = new ToggleGroup();
        FuncionarioDAO fdao = dbManager != null ? new FuncionarioDAO(dbManager) : new FuncionarioDAO();
        for (String op : listarOperadoresFormatados(fdao)) {
            ToggleButton chip = new ToggleButton(op);
            chip.setUserData(op);
            chip.setToggleGroup(group);
            chip.getStyleClass().add("quick-operator-chip");
            chip.setFocusTraversable(false);
            flow.getChildren().add(chip);
        }

        boxQuick.getChildren().addAll(topLabelRow, flow);

        Button btnCancelar = new Button("Cancelar");
        btnCancelar.getStyleClass().add("switch-btn-cancel");
        btnCancelar.setOnAction(e -> stage.close());

        Button btnConfirmar = new Button(textoBotaoConfirmar != null ? textoBotaoConfirmar : "Salvar Alteração");
        btnConfirmar.getStyleClass().add("switch-btn-confirm");
        btnConfirmar.setDisable(true);
        SVGPath checkIcon = new SVGPath();
        checkIcon.setContent("M9 16.17L4.83 12l-1.42 1.41L9 19 21 7l-1.41-1.41z");
        checkIcon.setFill(Color.WHITE);
        checkIcon.setScaleX(0.72);
        checkIcon.setScaleY(0.72);
        btnConfirmar.setGraphic(new Group(checkIcon));
        btnConfirmar.setGraphicTextGap(8);
        btnConfirmar.setOnAction(e -> {
            if (selecionadoRef.get() != null && !selecionadoRef.get().isBlank()) {
                confirmadoRef.set(selecionadoRef.get());
                stage.close();
            }
        });

        group.selectedToggleProperty().addListener((obs, o, n) -> {
            if (n instanceof ToggleButton tb && tb.getUserData() instanceof String nomeOp && !nomeOp.isBlank()) {
                selecionadoRef.set(nomeOp.trim());
                btnConfirmar.setDisable(false);
                boxQuick.getStyleClass().removeAll("quick-operator-strip-pending", "quick-operator-strip-selected");
                boxQuick.getStyleClass().add("quick-operator-strip-selected");
                lblStatus.getStyleClass().removeAll("operator-lock-pill-pending", "operator-lock-pill-ok");
                lblStatus.getStyleClass().add("operator-lock-pill-ok");
                lblStatus.setText("✓ " + nomeOp.trim());
            } else {
                selecionadoRef.set(null);
                btnConfirmar.setDisable(true);
                boxQuick.getStyleClass().removeAll("quick-operator-strip-pending", "quick-operator-strip-selected");
                boxQuick.getStyleClass().add("quick-operator-strip-pending");
                lblStatus.getStyleClass().removeAll("operator-lock-pill-pending", "operator-lock-pill-ok");
                lblStatus.getStyleClass().add("operator-lock-pill-pending");
                lblStatus.setText("Selecione um nome abaixo");
            }
        });

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox footer = new HBox(10, spacer, btnCancelar, btnConfirmar);
        footer.setAlignment(Pos.CENTER_RIGHT);
        footer.getStyleClass().add("base-modal-footer");

        body.getChildren().addAll(boxQuick, footer);
        root.getChildren().addAll(header, body);

        Scene scene = new Scene(root);
        var cssUrl = DialogHelper.class.getResource("/com/swstock/css/styles.css");
        if (cssUrl != null) {
            scene.getStylesheets().add(cssUrl.toExternalForm());
        }
        stage.setScene(scene);
        stage.sizeToScene();
        stage.centerOnScreen();
        stage.showAndWait();

        return Optional.ofNullable(confirmadoRef.get());
    }

    /**
     * Retorna diretamente o responsável logado na sessão ativa, eliminando a burocracia de
     * confirmações repetitivas a cada alteração. Caso a sessão ainda não esteja inicializada,
     * abre o diálogo de seleção.
     */
    public static Optional<String> solicitarResponsavel(Window owner, String titulo, String header) {
        String resp = SessionManager.getInstance().getResponsavelAtual();
        if (resp != null && !resp.trim().isEmpty()) {
            return Optional.of(resp.trim());
        }
        return abrirDialogSelecao(owner, titulo, header);
    }

    public static Optional<String> solicitarResponsavel() {
        return solicitarResponsavel(null, null, null);
    }

    public static Optional<String> solicitarResponsavel(String motivo) {
        return solicitarResponsavel(null, "Identificação do Responsável", motivo);
    }

    /**
     * Exibe um modal solicitando a identificação do funcionário responsável pela alteração.
     * Retorna Optional vazio se o usuário cancelar.
     */
    public static Optional<String> abrirDialogSelecao(Window owner, String titulo, String header) {
        Dialog<String> dialog = new Dialog<>();
        if (owner != null) {
            dialog.initOwner(owner);
        }
        dialog.setTitle(titulo != null ? titulo : "Identificação do Responsável");
        dialog.setHeaderText(header != null ? header : "Informe o funcionário responsável:");

        ButtonType btnConfirmar = new ButtonType("Confirmar", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(btnConfirmar, ButtonType.CANCEL);

        List<String> funcionarios = new ArrayList<>();
        try {
            FuncionarioDAO fdao = new FuncionarioDAO();
            funcionarios = fdao.getNomesFuncionarios();
        } catch (Exception ignored) {}

        if (funcionarios.isEmpty()) {
            funcionarios = List.of("Administrador", "Padrão");
        }

        ComboBox<String> cmbFuncionarios = new ComboBox<>(FXCollections.observableArrayList(funcionarios));
        cmbFuncionarios.setEditable(true);
        cmbFuncionarios.getSelectionModel().selectFirst();
        cmbFuncionarios.setMaxWidth(Double.MAX_VALUE);
        cmbFuncionarios.setStyle("-fx-font-size: 13px; -fx-padding: 4px;");

        VBox content = new VBox(10);
        content.getChildren().addAll(
                new Label("Selecione ou digite o nome do funcionário:"),
                cmbFuncionarios
        );
        content.setPrefWidth(350);

        dialog.getDialogPane().setContent(content);

        dialog.setResultConverter(dialogButton -> {
            if (dialogButton != null && (dialogButton == btnConfirmar || dialogButton.getButtonData() == ButtonBar.ButtonData.OK_DONE)) {
                String val = cmbFuncionarios.getEditor().getText();
                if (val == null || val.trim().isEmpty()) {
                    val = cmbFuncionarios.getValue();
                }
                return (val != null && !val.trim().isEmpty()) ? val.trim() : "Administrador";
            }
            return null;
        });

        return dialog.showAndWait();
    }
}
