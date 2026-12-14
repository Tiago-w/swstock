package com.swstock.controller;

import com.swstock.database.DatabaseManager;
import com.swstock.database.FuncionarioDAO;
import com.swstock.database.HistoricoEstoqueDAO;
import com.swstock.database.ProdutoCorDAO;
import com.swstock.database.ProdutoDAO;
import com.swstock.model.Funcionario;
import com.swstock.model.HistoricoEstoque;
import com.swstock.model.Produto;
import com.swstock.util.SessionManager;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.FlowPane;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.awt.GraphicsEnvironment;
import java.io.File;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class ProductDetailQuickOperatorTest {

    private static boolean javaFxAvailable = false;

    @BeforeAll
    static void initJavaFX() {
        if (isHeadless()) {
            javaFxAvailable = false;
            return;
        }
        try {
            Platform.startup(() -> {});
            javaFxAvailable = true;
        } catch (IllegalStateException ignored) {
            javaFxAvailable = true;
        } catch (Throwable t) {
            javaFxAvailable = false;
        }
    }

    private static boolean isHeadless() {
        if (GraphicsEnvironment.isHeadless()) {
            return true;
        }
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("linux")) {
            String display = System.getenv("DISPLAY");
            String wayland = System.getenv("WAYLAND_DISPLAY");
            return (display == null || display.isBlank()) && (wayland == null || wayland.isBlank());
        }
        return false;
    }

    @Test
    void testBotaoSalvarBloqueadoNoPadraoELiberadoApenasAoSelecionarOperador() throws Exception {
        Assumptions.assumeTrue(javaFxAvailable, "JavaFX indisponível em ambiente headless");

        File tempDb = File.createTempFile("test_quick_op_", ".db");
        tempDb.deleteOnExit();

        DatabaseManager db = DatabaseManager.getInstance(tempDb.getAbsolutePath());
        try {
            FuncionarioDAO funcDAO = new FuncionarioDAO(db);
            funcDAO.insert(new Funcionario("Lucas", "10"));
            funcDAO.insert(new Funcionario("Maria", "20"));

            ProdutoDAO prodDAO = new ProdutoDAO(db);
            Produto produto = new Produto(null, "Tinta Teste", "GERAL", 50.0, 60.0, "SKU-TEST-99", "Estante A1", 10, "", "");
            prodDAO.upsert(produto);

            // Mesmo com responsável ativo na sessão, o modal deve abrir TRAVADO (default sem seleção)
            SessionManager.getInstance().setResponsavelAtual("Administrador (01)");

            AtomicReference<Throwable> erro = new AtomicReference<>();
            CountDownLatch latch = new CountDownLatch(1);

            Platform.runLater(() -> {
                try {
                    FXMLLoader loader = new FXMLLoader(ProductDetailQuickOperatorTest.class.getResource("/com/swstock/view/ProductDetailModal.fxml"));
                    Parent root = loader.load();
                    assertNotNull(root);

                    ProductDetailController ctrl = loader.getController();
                    ctrl.setProdutoDAO(prodDAO);
                    ctrl.setProduto(produto);

                    Button btnSalvar = getField(ctrl, "btnSalvar", Button.class);
                    FlowPane flow = getField(ctrl, "flowOperadoresRapidos", FlowPane.class);

                    // 1. Estado default: nenhum botão selecionado e Salvar BLOQUEADO
                    assertNull(ctrl.getResponsavelEdicaoSelecionado(), "Não deve haver operador pré-selecionado ao abrir.");
                    assertTrue(btnSalvar.isDisabled(), "Botão Salvar deve iniciar bloqueado enquanto estiver no estado padrão.");
                    assertTrue(flow.getChildren().size() >= 2, "Deve renderizar botões rápidos para os operadores cadastrados.");

                    // 2. Um clique no botão rápido de 'Lucas (10)' desbloqueia imediatamente o Salvar
                    ToggleButton chipLucas = flow.getChildren().stream()
                            .filter(ToggleButton.class::isInstance)
                            .map(ToggleButton.class::cast)
                            .filter(tb -> "Lucas (10)".equals(tb.getText()))
                            .findFirst()
                            .orElseThrow(() -> new AssertionError("Chip rápido 'Lucas (10)' não encontrado."));

                    chipLucas.fire();
                    assertEquals("Lucas (10)", ctrl.getResponsavelEdicaoSelecionado());
                    assertFalse(btnSalvar.isDisabled(), "Botão Salvar deve ser liberado após selecionar quem editou.");

                    // 3. Desmarcar o chip volta ao estado padrão e bloqueia Salvar novamente
                    chipLucas.fire();
                    assertNull(ctrl.getResponsavelEdicaoSelecionado());
                    assertTrue(btnSalvar.isDisabled(), "Botão Salvar deve voltar a ficar bloqueado se desmarcar o operador.");

                    // 4. Seleciona 'Maria (20)' e confirma liberação
                    ctrl.selecionarOperadorRapido("Maria (20)");
                    assertEquals("Maria (20)", ctrl.getResponsavelEdicaoSelecionado());
                    assertFalse(btnSalvar.isDisabled());

                    // 5. Reabrir outro item reseta para padrão bloqueado
                    ctrl.setProduto(produto);
                    assertNull(ctrl.getResponsavelEdicaoSelecionado());
                    assertTrue(btnSalvar.isDisabled());
                } catch (Throwable t) {
                    erro.set(t);
                } finally {
                    latch.countDown();
                }
            });

            assertTrue(latch.await(10, TimeUnit.SECONDS));
            if (erro.get() != null) {
                throw new AssertionError("Falha no teste de seletor rápido de operador", erro.get());
            }

            // Garante que nenhuma alteração indevida foi gravada no histórico enquanto bloqueado
            HistoricoEstoqueDAO histDAO = new HistoricoEstoqueDAO(db);
            List<HistoricoEstoque> hist = histDAO.findByProduto(produto.getId());
            assertTrue(hist.isEmpty(), "Nenhuma movimentação deve ter sido salva antes da confirmação.");
        } finally {
            db.close();
        }
    }

    @Test
    void testSelecionarCorEspecificaDesbloqueiaQuantidadeSemErro() throws Exception {
        Assumptions.assumeTrue(javaFxAvailable, "JavaFX indisponível em ambiente headless");

        File tempDb = File.createTempFile("test_cor_select_", ".db");
        tempDb.deleteOnExit();

        DatabaseManager db = DatabaseManager.getInstance(tempDb.getAbsolutePath());
        try {
            ProdutoDAO prodDAO = new ProdutoDAO(db);
            Produto produto = new Produto(null, "Esmalte Teste Cores", "04 KILLING", 40.0, 45.0, "SKU-COR-01", "Estante B1", 10, "", "");
            prodDAO.upsert(produto);

            ProdutoCorDAO corDAO = new ProdutoCorDAO(db);
            corDAO.addCor(produto.getId(), "BRANCO", 4, "Admin");
            corDAO.addCor(produto.getId(), "PRETO", 6, "Admin");
            corDAO.addCor(produto.getId(), "VERMELHO", 9, "Admin");

            // Garante que consultas em ProdutoCorDAO não fecham a conexão singleton do SQLite
            assertFalse(db.getConnection().isClosed(), "Conexão SQLite deve permanecer aberta após consultas no ProdutoCorDAO.");

            AtomicReference<Throwable> erro = new AtomicReference<>();
            CountDownLatch latch = new CountDownLatch(1);

            Platform.runLater(() -> {
                try {
                    FXMLLoader loader = new FXMLLoader(ProductDetailQuickOperatorTest.class.getResource("/com/swstock/view/ProductDetailModal.fxml"));
                    Parent root = loader.load();
                    assertNotNull(root);

                    ProductDetailController ctrl = loader.getController();
                    ctrl.setProdutoDAO(prodDAO);
                    ctrl.setProduto(produto);

                    Button btnCorAtual = getField(ctrl, "btnCorAtual", Button.class);
                    TextField txtQuantidade = getField(ctrl, "txtQuantidade", TextField.class);

                    // Sem cor selecionada: quantidade travada com soma total (19)
                    assertTrue(txtQuantidade.isDisabled(), "Quantidade deve iniciar travada para produto com cores.");
                    assertEquals("19", txtQuantidade.getText());
                    assertFalse(ctrl.isDropdownInlineAberto());

                    // Abre o seletor inline (zero PopupWindow) e alterna múltiplas cores em sequência
                    btnCorAtual.fire();
                    assertTrue(ctrl.isDropdownInlineAberto(), "Dropdown inline de cores deve abrir dentro da cena.");

                    ctrl.fecharDropdownInline();
                    ctrl.selecionarCorPorIndice(1); // BRANCO (4)
                    assertFalse(txtQuantidade.isDisabled(), "Quantidade deve ser liberada ao selecionar a 1ª cor.");
                    assertEquals("4", txtQuantidade.getText(), "Deve exibir o estoque individual da cor BRANCO.");
                    assertTrue(btnCorAtual.getText().contains("BRANCO"));

                    // Seleciona a 2ª cor (PRETO, 6)
                    btnCorAtual.fire();
                    assertTrue(ctrl.isDropdownInlineAberto());
                    ctrl.fecharDropdownInline();
                    ctrl.selecionarCorPorIndice(2); // PRETO (6)
                    assertFalse(txtQuantidade.isDisabled(), "Quantidade deve permanecer liberada ao selecionar a 2ª cor.");
                    assertEquals("6", txtQuantidade.getText(), "Deve exibir o estoque individual da cor PRETO.");
                    assertTrue(btnCorAtual.getText().contains("PRETO"));

                    // Seleciona a 3ª cor (VERMELHO, 9) e volta para Nenhuma Cor (0)
                    ctrl.selecionarCorPorIndice(3);
                    assertEquals("9", txtQuantidade.getText());
                    ctrl.selecionarCorPorIndice(0);
                    assertTrue(txtQuantidade.isDisabled(), "Quantidade deve voltar a travar ao voltar para Estoque Geral.");
                    assertEquals("19", txtQuantidade.getText());

                    assertFalse(db.getConnection().isClosed(), "Conexão SQLite não deve ser fechada durante a edição.");
                } catch (Throwable t) {
                    erro.set(t);
                } finally {
                    latch.countDown();
                }
            });

            assertTrue(latch.await(10, TimeUnit.SECONDS));
            if (erro.get() != null) {
                throw new AssertionError("Falha ao selecionar cores no ProductDetailController", erro.get());
            }
        } finally {
            db.close();
        }
    }

    private static <T> T getField(Object target, String name, Class<T> type) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return type.cast(f.get(target));
    }
}
