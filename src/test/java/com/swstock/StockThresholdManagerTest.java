package com.swstock;

import com.swstock.database.ConfiguracaoDAO;
import com.swstock.database.DatabaseManager;
import com.swstock.database.ProdutoCorDAO;
import com.swstock.database.ProdutoDAO;
import com.swstock.model.Produto;
import com.swstock.model.ProdutoCor;
import com.swstock.service.XmlService;
import com.swstock.util.StockThresholdManager;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class StockThresholdManagerTest {

    @Test
    void testLimitePadraoPersistenciaECoresEstoque() throws Exception {
        File tempDb = File.createTempFile("test_stock_threshold_", ".db");
        tempDb.deleteOnExit();

        DatabaseManager db = DatabaseManager.getInstance(tempDb.getAbsolutePath());
        try {
            ConfiguracaoDAO configDAO = new ConfiguracaoDAO(db);
            StockThresholdManager manager = new StockThresholdManager(configDAO);

            // Valor padrão: ruim=0, baixo=5, bom=6
            assertEquals(0, manager.getLimiteEstoqueRuim());
            assertEquals(5, manager.getLimiteEstoqueBaixo());
            assertEquals(6, manager.getLimiteEstoqueBom());
            assertEquals("badge-stock-empty", manager.getBadgeStyleClass(0));
            assertEquals("badge-stock-low", manager.getBadgeStyleClass(1));
            assertEquals("badge-stock-low", manager.getBadgeStyleClass(5));
            assertEquals("badge-stock-ok", manager.getBadgeStyleClass(6));

            // Altera limite em que passa de verde para laranja para 12 unidades
            manager.setLimiteEstoqueBaixo(12);
            assertEquals(12, manager.getLimiteEstoqueBaixo());
            assertEquals("badge-stock-empty", manager.getBadgeStyleClass(0));
            assertEquals("badge-stock-low", manager.getBadgeStyleClass(12));
            assertEquals("badge-stock-ok", manager.getBadgeStyleClass(13));
            assertEquals("POUCO ESTOQUE", manager.getStatusTexto(12));
            assertEquals("EM ESTOQUE", manager.getStatusTexto(13));
            assertEquals("SEM ESTOQUE", manager.getStatusTexto(0));
            assertTrue(manager.isEstoqueBaixo(12));
            assertFalse(manager.isEstoqueBaixo(13));
            assertTrue(manager.isEstoqueDisponivelRegular(13));

            // Verifica persistência no SQLite em nova instância
            StockThresholdManager recarregado = new StockThresholdManager(configDAO);
            assertEquals(12, recarregado.getLimiteEstoqueBaixo());

            // Limite 0 desativa a faixa laranja (1+ fica verde, 0 fica vermelho)
            recarregado.setLimiteEstoqueBaixo(0);
            assertEquals(0, recarregado.getLimiteEstoqueBaixo());
            assertEquals("badge-stock-empty", recarregado.getBadgeStyleClass(0));
            assertEquals("badge-stock-ok", recarregado.getBadgeStyleClass(1));
            assertFalse(recarregado.isEstoqueBaixo(1));
        } finally {
            db.close();
        }
    }

    @Test
    void testLimitesIndividuaisPorProdutoEAplicacaoPadraoComEscopo() throws Exception {
        File tempDb = File.createTempFile("test_stock_per_product_", ".db");
        tempDb.deleteOnExit();

        DatabaseManager db = DatabaseManager.getInstance(tempDb.getAbsolutePath());
        try {
            ConfiguracaoDAO configDAO = new ConfiguracaoDAO(db);
            ProdutoDAO produtoDAO = new ProdutoDAO(db);
            StockThresholdManager manager = new StockThresholdManager(configDAO);

            // Produto A: sem limites próprios (segue o padrão global 0 / 5 / 6)
            Produto prodPadrao = new Produto("Tinta Padrao", "GERAL", 50.0, 55.0, "SKU-PAD-1", "A1", 4, "", "");
            produtoDAO.insert(prodPadrao);

            // Produto B: limites individuais próprios (Ruim <= 3, Baixo 4..10, Bom >= 11)
            Produto prodCustom = new Produto("Tinta Custom", "GERAL", 80.0, 85.0, "SKU-CUS-1", "A2", 3, "", "");
            prodCustom.setLimiteEstoqueRuim(3);
            prodCustom.setLimiteEstoqueBaixo(10);
            produtoDAO.insert(prodCustom);

            // Recarrega do SQLite para garantir persistência real das colunas nullable
            Produto loadedPadrao = produtoDAO.findById(prodPadrao.getId());
            Produto loadedCustom = produtoDAO.findById(prodCustom.getId());
            assertNotNull(loadedPadrao);
            assertNotNull(loadedCustom);
            assertFalse(loadedPadrao.hasLimiteEstoquePersonalizado());
            assertNull(loadedPadrao.getLimiteEstoqueRuim());
            assertNull(loadedPadrao.getLimiteEstoqueBaixo());

            assertTrue(loadedCustom.hasLimiteEstoquePersonalizado());
            assertEquals(3, loadedCustom.getLimiteEstoqueRuim());
            assertEquals(10, loadedCustom.getLimiteEstoqueBaixo());
            assertEquals(1, produtoDAO.countProdutosComLimitePersonalizado());

            // Avalia cores de cada produto
            // ProdPadrao (qtd=4, padrão 0/5): Laranja
            assertEquals("badge-stock-low", manager.getBadgeStyleClass(loadedPadrao));
            assertTrue(manager.isEstoqueBaixo(loadedPadrao));

            // ProdCustom (qtd=3, próprio 3/10): Vermelho (Ruim)
            assertEquals("badge-stock-empty", manager.getBadgeStyleClass(loadedCustom));
            assertTrue(manager.isEstoqueRuim(loadedCustom));
            assertEquals("ESTOQUE RUIM", manager.getStatusTexto(loadedCustom));

            // Com qtd=8 no ProdCustom (próprio 3/10): Laranja (mesmo que no padrão global 8 fosse Verde!)
            assertEquals("badge-stock-low", manager.getBadgeStyleClass(8, loadedCustom));
            assertEquals("badge-stock-ok", manager.getBadgeStyleClass(8, loadedPadrao));

            // Com qtd=11 no ProdCustom (próprio 3/10): Verde
            assertEquals("badge-stock-ok", manager.getBadgeStyleClass(11, loadedCustom));

            // 1) Aplica novo padrão (Ruim <= 2, Baixo <= 8) APENAS para os que NÃO possuem valores setados
            int resetados = manager.aplicarPadraoProdutos(2, 8, false, produtoDAO);
            assertEquals(0, resetados);
            assertEquals(2, manager.getLimiteEstoqueRuim());
            assertEquals(8, manager.getLimiteEstoqueBaixo());
            assertEquals(9, manager.getLimiteEstoqueBom());
            assertEquals(1, produtoDAO.countProdutosComLimitePersonalizado());

            loadedPadrao = produtoDAO.findById(prodPadrao.getId());
            loadedCustom = produtoDAO.findById(prodCustom.getId());
            // Produto sem valor setado herdou o novo padrão (2 / 8)
            assertEquals(2, manager.getLimiteRuimEfetivo(loadedPadrao));
            assertEquals(8, manager.getLimiteBaixoEfetivo(loadedPadrao));
            assertEquals("badge-stock-empty", manager.getBadgeStyleClass(2, loadedPadrao));
            assertEquals("badge-stock-low", manager.getBadgeStyleClass(8, loadedPadrao));
            assertEquals("badge-stock-ok", manager.getBadgeStyleClass(9, loadedPadrao));
            // Produto com valor setado permaneceu intacto (3 / 10)!
            assertEquals(3, loadedCustom.getLimiteEstoqueRuim());
            assertEquals(10, loadedCustom.getLimiteEstoqueBaixo());
            assertEquals("badge-stock-empty", manager.getBadgeStyleClass(3, loadedCustom));
            assertEquals("badge-stock-low", manager.getBadgeStyleClass(10, loadedCustom));

            // 2) Exporta e reimporta XML preservando os limites personalizados
            File tempXml = File.createTempFile("test_limits_backup_", ".xml");
            tempXml.deleteOnExit();
            XmlService xmlService = new XmlService(db);
            xmlService.exportarProdutos(tempXml);

            File tempDb2 = File.createTempFile("test_stock_restore_", ".db");
            tempDb2.deleteOnExit();
            DatabaseManager db2 = DatabaseManager.getInstance(tempDb2.getAbsolutePath());
            try {
                XmlService xmlService2 = new XmlService(db2);
                XmlService.ImportResult res = xmlService2.importarProdutos(tempXml);
                assertTrue(res.erros().isEmpty());
                ProdutoDAO dao2 = new ProdutoDAO(db2);
                Produto restoredCustom = dao2.findByCodigoLoja("SKU-CUS-1");
                Produto restoredPadrao = dao2.findByCodigoLoja("SKU-PAD-1");
                assertNotNull(restoredCustom);
                assertNotNull(restoredPadrao);
                assertEquals(3, restoredCustom.getLimiteEstoqueRuim());
                assertEquals(10, restoredCustom.getLimiteEstoqueBaixo());
                assertFalse(restoredPadrao.hasLimiteEstoquePersonalizado());
            } finally {
                db2.close();
            }

            // Reabre db original para testar opção "Para todos os produtos"
            db = DatabaseManager.getInstance(tempDb.getAbsolutePath());
            configDAO = new ConfiguracaoDAO(db);
            produtoDAO = new ProdutoDAO(db);
            manager = new StockThresholdManager(configDAO);

            // 3) Aplica novo padrão (Ruim <= 1, Baixo <= 6) PARA TODOS OS PRODUTOS
            int resetadosTodos = manager.aplicarPadraoProdutos(1, 6, true, produtoDAO);
            assertEquals(1, resetadosTodos);
            assertEquals(0, produtoDAO.countProdutosComLimitePersonalizado());

            loadedCustom = produtoDAO.findByCodigoLoja("SKU-CUS-1");
            assertNotNull(loadedCustom);
            assertFalse(loadedCustom.hasLimiteEstoquePersonalizado());
            assertNull(loadedCustom.getLimiteEstoqueRuim());
            assertNull(loadedCustom.getLimiteEstoqueBaixo());
            // Agora o produto antes personalizado segue o novo padrão (1 / 6)
            assertEquals("badge-stock-empty", manager.getBadgeStyleClass(1, loadedCustom));
            assertEquals("badge-stock-low", manager.getBadgeStyleClass(6, loadedCustom));
            assertEquals("badge-stock-ok", manager.getBadgeStyleClass(7, loadedCustom));
        } finally {
            db.close();
        }
    }

    @Test
    void testLimitesIndependentesPorCorEAvaliacaoProdutoMultiCores() throws Exception {
        File tempDb = File.createTempFile("test_stock_multicor_", ".db");
        tempDb.deleteOnExit();

        DatabaseManager db = DatabaseManager.getInstance(tempDb.getAbsolutePath());
        try {
            ConfiguracaoDAO configDAO = new ConfiguracaoDAO(db);
            ProdutoDAO produtoDAO = new ProdutoDAO(db);
            ProdutoCorDAO produtoCorDAO = new ProdutoCorDAO(db);
            StockThresholdManager manager = new StockThresholdManager(configDAO);

            // 1) Verifica alteração independente dos 3 limites globais (Ruim=2, Baixo=6, Bom=12)
            manager.setLimitesPadrao(2, 6, 12);
            StockThresholdManager recarregado = new StockThresholdManager(configDAO);
            assertEquals(2, recarregado.getLimiteEstoqueRuim());
            assertEquals(6, recarregado.getLimiteEstoqueBaixo());
            assertEquals(12, recarregado.getLimiteEstoqueBom());
            assertEquals("badge-stock-empty", recarregado.getBadgeStyleClass(2));
            assertEquals("badge-stock-low", recarregado.getBadgeStyleClass(6));
            assertEquals("badge-stock-low", recarregado.getBadgeStyleClass(11));
            assertEquals("badge-stock-ok", recarregado.getBadgeStyleClass(12));

            // Restaura padrão 0 / 5 / 6 para testar cenário de Spray com 650 unidades somadas
            manager.setLimitesPadrao(0, 5, 6);

            Produto spray = new Produto("SPRAY CORES LISAS 300ML", "09 SPRAY", 25.0, 28.0, "SKU-SPRAY-1", "A1", 0, "", "");
            produtoDAO.insert(spray);

            produtoCorDAO.addCor(spray.getId(), null, "AMARELO", 300, "Admin");
            produtoCorDAO.addCor(spray.getId(), null, "AZUL", 348, "Admin");
            produtoCorDAO.addCor(spray.getId(), null, "BEGE", 2, "Admin");
            int total = produtoCorDAO.sincronizarEstoquesSubcategoriasEProduto(spray.getId());
            spray.setQuantidade(total);
            assertEquals(650, spray.getQuantidade());

            // Mesmo com 650 unidades somadas, BEGE tem 2 un. (Laranja) -> produto deve ser sinalizado BAIXO (Laranja), não Verde!
            List<ProdutoCor> cores = produtoCorDAO.findByProdutoId(spray.getId());
            StockThresholdManager.ResumoEstoqueProduto resumoBaixo = manager.avaliarProduto(spray, cores, List.of());
            assertTrue(resumoBaixo.avaliadoPorVariacoes());
            assertEquals(StockThresholdManager.NivelEstoque.BAIXO, resumoBaixo.nivelGeral());
            assertEquals("badge-stock-low", resumoBaixo.getBadgeStyleClass());
            assertEquals(1, resumoBaixo.variacoesBaixas());
            assertEquals(0, resumoBaixo.variacoesRuins());
            assertEquals("650 un. (1 baixa)", resumoBaixo.formatarTextoBadge(650));

            // Adiciona BRANCO zerado (0 un.) -> agora produto deve ser sinalizado RUIM (Vermelho)!
            produtoCorDAO.addCor(spray.getId(), null, "BRANCO", 0, "Admin");
            cores = produtoCorDAO.findByProdutoId(spray.getId());
            StockThresholdManager.ResumoEstoqueProduto resumoRuim = manager.avaliarProduto(spray, cores, List.of());
            assertEquals(StockThresholdManager.NivelEstoque.RUIM, resumoRuim.nivelGeral());
            assertEquals("badge-stock-empty", resumoRuim.getBadgeStyleClass());
            assertEquals(1, resumoRuim.variacoesRuins());
            assertEquals(1, resumoRuim.variacoesBaixas());
            assertEquals("650 un. (1 ruim)", resumoRuim.formatarTextoBadge(650));

            // 2) Define limites individuais independentes numa cor específica (AMARELO: Ruim<=5, Baixo<=10, Bom>=400)
            ProdutoCor corAmarelo = cores.stream().filter(c -> "AMARELO".equals(c.getNomeCor())).findFirst().orElseThrow();
            assertTrue(produtoCorDAO.updateLimitesEstoque(corAmarelo.getId(), 400, 10, 5));
            assertEquals(1, produtoCorDAO.countCoresComLimitePersonalizado());

            ProdutoCor reloadedAmarelo = produtoCorDAO.findById(corAmarelo.getId());
            assertNotNull(reloadedAmarelo);
            assertTrue(reloadedAmarelo.hasLimiteEstoquePersonalizado());
            assertEquals(400, reloadedAmarelo.getLimiteEstoqueBom());
            assertEquals(10, reloadedAmarelo.getLimiteEstoqueBaixo());
            assertEquals(5, reloadedAmarelo.getLimiteEstoqueRuim());
            // Com 300 un. e Bom>=400 nesta cor, AMARELO fica Laranja (enquanto AZUL com 348 un. continua Verde!)
            assertEquals("badge-stock-low", manager.getBadgeStyleClass(reloadedAmarelo, spray));

            // 3) Backup XML preserva os limites personalizados da cor
            File tempXml = File.createTempFile("test_cor_limits_", ".xml");
            tempXml.deleteOnExit();
            new XmlService(db).exportarProdutos(tempXml);

            File tempDb2 = File.createTempFile("test_cor_restore_", ".db");
            tempDb2.deleteOnExit();
            DatabaseManager db2 = DatabaseManager.getInstance(tempDb2.getAbsolutePath());
            try {
                XmlService.ImportResult res = new XmlService(db2).importarProdutos(tempXml);
                assertTrue(res.erros().isEmpty());
                Produto sprayRestaurado = new ProdutoDAO(db2).findByCodigoLoja("SKU-SPRAY-1");
                assertNotNull(sprayRestaurado);
                List<ProdutoCor> coresRestauradas = new ProdutoCorDAO(db2).findByProdutoId(sprayRestaurado.getId());
                ProdutoCor amareloRest = coresRestauradas.stream().filter(c -> "AMARELO".equals(c.getNomeCor())).findFirst().orElseThrow();
                assertEquals(400, amareloRest.getLimiteEstoqueBom());
                assertEquals(10, amareloRest.getLimiteEstoqueBaixo());
                assertEquals(5, amareloRest.getLimiteEstoqueRuim());
            } finally {
                db2.close();
            }

            // 4) Reabre db original e confirma que "Apenas sem valores setados" preserva limites da cor,
            //    enquanto "Para todos os produtos" limpa também os limites das cores
            db = DatabaseManager.getInstance(tempDb.getAbsolutePath());
            configDAO = new ConfiguracaoDAO(db);
            produtoDAO = new ProdutoDAO(db);
            produtoCorDAO = new ProdutoCorDAO(db);
            manager = new StockThresholdManager(configDAO);

            manager.aplicarPadraoProdutos(1, 4, 8, false, produtoDAO, produtoCorDAO);
            assertEquals(1, produtoCorDAO.countCoresComLimitePersonalizado());

            manager.aplicarPadraoProdutos(1, 4, 8, true, produtoDAO, produtoCorDAO);
            assertEquals(0, produtoCorDAO.countCoresComLimitePersonalizado());
        } finally {
            db.close();
        }
    }
}
