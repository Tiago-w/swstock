package com.swstock;

import com.swstock.database.ConfiguracaoDAO;
import com.swstock.database.DatabaseManager;
import com.swstock.util.StockThresholdManager;
import org.junit.jupiter.api.Test;

import java.io.File;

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

            // Valor padrão: 5 un.
            assertEquals(5, manager.getLimiteEstoqueBaixo());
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
}
