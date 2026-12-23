package com.swstock.database;

import com.swstock.model.ProdutoCor;

import java.sql.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Data Access Object para gerenciar as cores e variações de estoque dos
 * produtos no SQLite,
 * incluindo vínculo direto com subcategorias múltiplas (produto_subcategorias).
 */
public class ProdutoCorDAO {

    private static final Logger LOGGER = Logger.getLogger(ProdutoCorDAO.class.getName());
    private final DatabaseManager dbManager;

    public ProdutoCorDAO() {
        this.dbManager = DatabaseManager.getInstance();
    }

    public ProdutoCorDAO(DatabaseManager dbManager) {
        this.dbManager = dbManager;
    }

    public DatabaseManager getDatabaseManager() {
        return dbManager;
    }

    private ProdutoCor mapRow(ResultSet rs) throws SQLException {
        int subIdRaw = rs.getInt("subcategoria_id");
        Integer subId = rs.wasNull() ? null : subIdRaw;
        ProdutoCor cor = new ProdutoCor(
                rs.getInt("id"),
                rs.getInt("produto_id"),
                subId,
                rs.getString("nome_subcategoria"),
                rs.getString("nome_cor"),
                rs.getInt("quantidade"));
        try {
            Object limBom = rs.getObject("limite_estoque_bom");
            if (limBom instanceof Number n) {
                cor.setLimiteEstoqueBom(n.intValue());
            }
        } catch (SQLException ignored) {}
        try {
            Object limBaixo = rs.getObject("limite_estoque_baixo");
            if (limBaixo instanceof Number n) {
                cor.setLimiteEstoqueBaixo(n.intValue());
            }
        } catch (SQLException ignored) {}
        try {
            Object limRuim = rs.getObject("limite_estoque_ruim");
            if (limRuim instanceof Number n) {
                cor.setLimiteEstoqueRuim(n.intValue());
            }
        } catch (SQLException ignored) {}
        return cor;
    }

    /**
     * Retorna todas as cores cadastradas para um produto, ordenadas
     * alfabeticamente.
     */
    public List<ProdutoCor> findByProdutoId(int produtoId) throws SQLException {
        List<ProdutoCor> lista = new ArrayList<>();
        String sql = """
                SELECT pc.id, pc.produto_id, pc.subcategoria_id, ps.nome_subcategoria, pc.nome_cor, pc.quantidade,
                       pc.limite_estoque_bom, pc.limite_estoque_baixo, pc.limite_estoque_ruim
                FROM produto_cores pc
                LEFT JOIN produto_subcategorias ps ON ps.id = pc.subcategoria_id
                WHERE pc.produto_id = ?
                ORDER BY pc.nome_cor ASC, ps.nome_subcategoria ASC
                """;

        Connection conn = dbManager.getConnection();
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, produtoId);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    lista.add(mapRow(rs));
                }
            }
        }
        return lista;
    }

    /**
     * Retorna as cores cadastradas para um produto em uma subcategoria específica
     * (ou as cores sem subcategoria vinculada caso subcategoriaId seja null).
     */
    public List<ProdutoCor> findByProdutoAndSubcategoria(int produtoId, Integer subcategoriaId) throws SQLException {
        List<ProdutoCor> lista = new ArrayList<>();
        String sql = subcategoriaId == null
                ? """
                        SELECT pc.id, pc.produto_id, pc.subcategoria_id, ps.nome_subcategoria, pc.nome_cor, pc.quantidade,
                               pc.limite_estoque_bom, pc.limite_estoque_baixo, pc.limite_estoque_ruim
                        FROM produto_cores pc
                        LEFT JOIN produto_subcategorias ps ON ps.id = pc.subcategoria_id
                        WHERE pc.produto_id = ? AND pc.subcategoria_id IS NULL
                        ORDER BY pc.nome_cor ASC
                        """
                : """
                        SELECT pc.id, pc.produto_id, pc.subcategoria_id, ps.nome_subcategoria, pc.nome_cor, pc.quantidade,
                               pc.limite_estoque_bom, pc.limite_estoque_baixo, pc.limite_estoque_ruim
                        FROM produto_cores pc
                        LEFT JOIN produto_subcategorias ps ON ps.id = pc.subcategoria_id
                        WHERE pc.produto_id = ? AND pc.subcategoria_id = ?
                        ORDER BY pc.nome_cor ASC
                        """;

        Connection conn = dbManager.getConnection();
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, produtoId);
            if (subcategoriaId != null) {
                stmt.setInt(2, subcategoriaId);
            }
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    lista.add(mapRow(rs));
                }
            }
        }
        return lista;
    }

    /**
     * Retorna uma cor específica por ID.
     */
    public ProdutoCor findById(int id) throws SQLException {
        String sql = """
                SELECT pc.id, pc.produto_id, pc.subcategoria_id, ps.nome_subcategoria, pc.nome_cor, pc.quantidade,
                       pc.limite_estoque_bom, pc.limite_estoque_baixo, pc.limite_estoque_ruim
                FROM produto_cores pc
                LEFT JOIN produto_subcategorias ps ON ps.id = pc.subcategoria_id
                WHERE pc.id = ?
                """;
        Connection conn = dbManager.getConnection();
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, id);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return mapRow(rs);
                }
            }
        }
        return null;
    }

    private String buscarNomeSubcategoria(Integer subcategoriaId) {
        if (subcategoriaId == null)
            return null;
        String sql = "SELECT nome_subcategoria FROM produto_subcategorias WHERE id = ?";
        Connection conn = dbManager.getConnection();
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, subcategoriaId);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    String nome = rs.getString("nome_subcategoria");
                    return (nome != null && !nome.trim().isEmpty()) ? nome.trim() : null;
                }
            }
        } catch (SQLException ignored) {
        }
        return null;
    }

    private String formatarIdentificadorCor(String nomeCor, String nomeSubcategoria) {
        if (nomeSubcategoria != null && !nomeSubcategoria.trim().isEmpty()) {
            return nomeCor + " - " + nomeSubcategoria.trim();
        }
        return nomeCor;
    }

    private boolean subcategoriaPertenceAoProduto(Connection conn, int subcategoriaId, int produtoId)
            throws SQLException {
        String sql = "SELECT 1 FROM produto_subcategorias WHERE id = ? AND produto_id = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, subcategoriaId);
            stmt.setInt(2, produtoId);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next();
            }
        }
    }

    /**
     * Adiciona uma nova cor vinculada opcionalmente a uma subcategoria do produto.
     */
    public boolean addCor(int produtoId, Integer subcategoriaId, String nomeCor, int quantidadeInicial,
            String responsavel) throws SQLException {
        if (nomeCor == null || nomeCor.trim().isEmpty()) {
            return false;
        }
        String nomeLimpo = nomeCor.trim().toUpperCase();
        int qtdLimpa = Math.max(0, quantidadeInicial);
        String sql = "INSERT INTO produto_cores (produto_id, subcategoria_id, nome_cor, quantidade) VALUES (?, ?, ?, ?)";
        Connection conn = dbManager.getConnection();
        if (subcategoriaId != null && !subcategoriaPertenceAoProduto(conn, subcategoriaId, produtoId)) {
            throw new SQLException("A subcategoria informada não pertence ao produto.");
        }
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, produtoId);
            if (subcategoriaId != null) {
                stmt.setInt(2, subcategoriaId);
            } else {
                stmt.setNull(2, Types.INTEGER);
            }
            stmt.setString(3, nomeLimpo);
            stmt.setInt(4, qtdLimpa);
            int affected = stmt.executeUpdate();

            String resp = (responsavel != null && !responsavel.trim().isEmpty()) ? responsavel : "Não informado";
            if (affected > 0) {
                String nomeSub = buscarNomeSubcategoria(subcategoriaId);
                String rotulo = formatarIdentificadorCor(nomeLimpo, nomeSub);
                if (qtdLimpa > 0) {
                    registrarHistoricoCor(produtoId, rotulo, 0, qtdLimpa,
                            "Cadastro de cor [" + rotulo + "] / Modificação de estoque", resp);
                } else {
                    registrarHistoricoCor(produtoId, rotulo, 0, 0,
                            "Cadastro de cor [" + rotulo + "]", resp);
                }
                if (subcategoriaId != null) {
                    sincronizarEstoquesSubcategoriasEProduto(produtoId);
                }
            }
            return affected > 0;
        }
    }

    /**
     * Adiciona uma nova cor para o produto informando o funcionário responsável.
     * Regras de motivo:
     * - Sem estoque inicial: "Cadastro de cor [NOME]"
     * - Com estoque inicial: "Cadastro de cor [NOME] / Modificação de estoque"
     */
    public boolean addCor(int produtoId, String nomeCor, int quantidadeInicial, String responsavel)
            throws SQLException {
        return addCor(produtoId, null, nomeCor, quantidadeInicial, responsavel);
    }

    public boolean addCor(int produtoId, String nomeCor, int quantidadeInicial) throws SQLException {
        return addCor(produtoId, null, nomeCor, quantidadeInicial, "Não informado");
    }

    /**
     * Atualiza a quantidade em estoque de uma cor específica e registra no
     * histórico.
     */
    public boolean updateQuantidade(int corId, int novaQtd, String motivo, String responsavel) throws SQLException {
        ProdutoCor corAtual = findById(corId);
        if (corAtual == null) {
            return false;
        }

        novaQtd = Math.max(0, novaQtd);
        int qtdAnterior = corAtual.getQuantidade();
        if (qtdAnterior == novaQtd) {
            return true;
        }

        String sql = "UPDATE produto_cores SET quantidade = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?";
        Connection conn = dbManager.getConnection();
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, novaQtd);
            stmt.setInt(2, corId);
            int affected = stmt.executeUpdate();

            if (affected > 0) {
                String rotulo = formatarIdentificadorCor(corAtual.getNomeCor(), corAtual.getNomeSubcategoria());
                String mot = (motivo != null && !motivo.trim().isEmpty()) ? motivo
                        : "Modificação de estoque [" + rotulo + "]";
                registrarHistoricoCor(corAtual.getProdutoId(), rotulo, qtdAnterior, novaQtd, mot, responsavel);
                if (corAtual.getSubcategoriaId() != null) {
                    sincronizarEstoquesSubcategoriasEProduto(corAtual.getProdutoId());
                }
            }
            return affected > 0;
        }
    }

    /**
     * Vincula ou transfere uma cor existente para outra subcategoria do mesmo
     * produto,
     * recalculando imediatamente os saldos da subcategoria anterior, da nova
     * subcategoria e do produto.
     */
    public boolean updateSubcategoriaCor(int corId, Integer novaSubcategoriaId, String responsavel)
            throws SQLException {
        ProdutoCor corAtual = findById(corId);
        if (corAtual == null) {
            return false;
        }
        Integer subAnteriorId = corAtual.getSubcategoriaId();
        Connection conn = dbManager.getConnection();
        if (novaSubcategoriaId != null
                && !subcategoriaPertenceAoProduto(conn, novaSubcategoriaId, corAtual.getProdutoId())) {
            throw new SQLException("A subcategoria informada não pertence ao produto da cor.");
        }
        if (Objects.equals(subAnteriorId, novaSubcategoriaId)) {
            return true;
        }

        String sql = "UPDATE produto_cores SET subcategoria_id = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            if (novaSubcategoriaId != null) {
                stmt.setInt(1, novaSubcategoriaId);
            } else {
                stmt.setNull(1, Types.INTEGER);
            }
            stmt.setInt(2, corId);
            int affected = stmt.executeUpdate();
            if (affected > 0) {
                if (subAnteriorId != null) {
                    atualizarSaldoSubcategoriaPelasCores(subAnteriorId);
                }
                sincronizarEstoquesSubcategoriasEProduto(corAtual.getProdutoId());
                String nomeNovaSub = buscarNomeSubcategoria(novaSubcategoriaId);
                String descDestino = nomeNovaSub != null ? nomeNovaSub : "Sem Subcategoria";
                String resp = (responsavel != null && !responsavel.trim().isEmpty()) ? responsavel : "Não informado";
                registrarHistoricoCor(
                        corAtual.getProdutoId(),
                        corAtual.getNomeCor(),
                        corAtual.getQuantidade(),
                        corAtual.getQuantidade(),
                        "Vínculo de cor [" + corAtual.getNomeCor() + "] -> Subcategoria [" + descDestino + "]",
                        resp);
            }
            return affected > 0;
        }
    }

    /**
     * Exclui uma cor de um produto informando o responsável:
     * Motivo: "Exclusão de cor [NOME]"
     */
    public boolean deleteCor(int corId, String responsavel) throws SQLException {
        ProdutoCor cor = findById(corId);
        if (cor == null) {
            return false;
        }
        String resp = (responsavel != null && !responsavel.trim().isEmpty()) ? responsavel : "Não informado";
        String rotulo = formatarIdentificadorCor(cor.getNomeCor(), cor.getNomeSubcategoria());
        registrarHistoricoCor(cor.getProdutoId(), rotulo, cor.getQuantidade(), 0, "Exclusão de cor [" + rotulo + "]",
                resp);

        String sql = "DELETE FROM produto_cores WHERE id = ?";
        Connection conn = dbManager.getConnection();
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, corId);
            boolean deleted = stmt.executeUpdate() > 0;
            if (deleted && cor.getSubcategoriaId() != null) {
                atualizarSaldoSubcategoriaPelasCores(cor.getSubcategoriaId());
                sincronizarEstoquesSubcategoriasEProduto(cor.getProdutoId());
            }
            return deleted;
        }
    }

    public boolean deleteCor(int corId) throws SQLException {
        return deleteCor(corId, "Não informado");
    }

    private void atualizarSaldoSubcategoriaPelasCores(int subcategoriaId) throws SQLException {
        int soma = getTotalQuantidadeCoresPorSubcategoria(subcategoriaId);
        String sql = "UPDATE produto_subcategorias SET quantidade = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?";
        Connection conn = dbManager.getConnection();
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, soma);
            stmt.setInt(2, subcategoriaId);
            stmt.executeUpdate();
        }
    }

    /**
     * Recalcula e sincroniza os estoques de todas as subcategorias que possuem
     * cores vinculadas
     * e atualiza o estoque total consolidado na tabela 'produtos', sem duplicar
     * contagens.
     */
    public int sincronizarEstoquesSubcategoriasEProduto(int produtoId) throws SQLException {
        Connection conn = dbManager.getConnection();

        List<ProdutoCor> cores = findByProdutoId(produtoId);
        Map<Integer, Integer> somaCoresPorSub = new HashMap<>();
        Set<Integer> subsComCores = new HashSet<>();
        int somaCoresSemSub = 0;

        for (ProdutoCor c : cores) {
            int q = c.getQuantidade() != null ? c.getQuantidade() : 0;
            if (c.getSubcategoriaId() != null) {
                subsComCores.add(c.getSubcategoriaId());
                somaCoresPorSub.merge(c.getSubcategoriaId(), q, Integer::sum);
            } else {
                somaCoresSemSub += q;
            }
        }

        List<int[]> subRows = new ArrayList<>();
        try (PreparedStatement stmt = conn.prepareStatement(
                "SELECT id, quantidade FROM produto_subcategorias WHERE produto_id = ? ORDER BY id ASC")) {
            stmt.setInt(1, produtoId);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    subRows.add(new int[] { rs.getInt("id"), rs.getInt("quantidade") });
                }
            }
        }

        if (subRows.isEmpty()) {
            if (!cores.isEmpty()) {
                int totalCores = somaCoresSemSub + somaCoresPorSub.values().stream().mapToInt(Integer::intValue).sum();
                atualizarQuantidadeProdutoSemHistorico(conn, produtoId, totalCores);
                return totalCores;
            }
            return obterQuantidadeAtualProduto(conn, produtoId);
        }

        // Caso legado de 1 única subcategoria com cores ainda sem subcategoria_id
        // preenchido
        if (subRows.size() == 1 && subsComCores.isEmpty() && !cores.isEmpty()) {
            int unicaSubId = subRows.get(0)[0];
            try (PreparedStatement upCor = conn.prepareStatement(
                    "UPDATE produto_cores SET subcategoria_id = ? WHERE produto_id = ? AND subcategoria_id IS NULL")) {
                upCor.setInt(1, unicaSubId);
                upCor.setInt(2, produtoId);
                upCor.executeUpdate();
            }
            subsComCores.add(unicaSubId);
            somaCoresPorSub.put(unicaSubId, somaCoresSemSub);
            somaCoresSemSub = 0;
        }

        int totalProduto = 0;
        try (PreparedStatement upSub = conn.prepareStatement(
                "UPDATE produto_subcategorias SET quantidade = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?")) {
            for (int[] row : subRows) {
                int sId = row[0];
                int qtdAtualSub = row[1];
                if (subsComCores.contains(sId)) {
                    int somaSub = somaCoresPorSub.getOrDefault(sId, 0);
                    if (qtdAtualSub != somaSub) {
                        upSub.setInt(1, somaSub);
                        upSub.setInt(2, sId);
                        upSub.executeUpdate();
                    }
                    totalProduto += somaSub;
                } else {
                    totalProduto += qtdAtualSub;
                }
            }
        }

        // Se ainda existirem cores legadas sem subcategoria em produto
        // multi-subcategoria, inclui no total
        if (somaCoresSemSub > 0) {
            totalProduto += somaCoresSemSub;
        }

        atualizarQuantidadeProdutoSemHistorico(conn, produtoId, totalProduto);
        return totalProduto;
    }

    private void atualizarQuantidadeProdutoSemHistorico(Connection conn, int produtoId, int novaQtd)
            throws SQLException {
        try (PreparedStatement stmt = conn.prepareStatement(
                "UPDATE produtos SET quantidade = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?")) {
            stmt.setInt(1, Math.max(0, novaQtd));
            stmt.setInt(2, produtoId);
            stmt.executeUpdate();
        }
    }

    private int obterQuantidadeAtualProduto(Connection conn, int produtoId) throws SQLException {
        try (PreparedStatement stmt = conn.prepareStatement("SELECT quantidade FROM produtos WHERE id = ?")) {
            stmt.setInt(1, produtoId);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt("quantidade");
                }
            }
        }
        return 0;
    }

    /**
     * Retorna a soma de unidades de todas as cores cadastradas para o produto.
     */
    public int getTotalQuantidadeCores(int produtoId) throws SQLException {
        String sql = "SELECT SUM(quantidade) as total FROM produto_cores WHERE produto_id = ?";
        Connection conn = dbManager.getConnection();
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, produtoId);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt("total");
                }
            }
        }
        return 0;
    }

    /**
     * Retorna a soma de unidades das cores vinculadas a uma subcategoria
     * específica.
     */
    public int getTotalQuantidadeCoresPorSubcategoria(int subcategoriaId) throws SQLException {
        String sql = "SELECT COALESCE(SUM(quantidade), 0) as total FROM produto_cores WHERE subcategoria_id = ?";
        Connection conn = dbManager.getConnection();
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, subcategoriaId);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt("total");
                }
            }
        }
        return 0;
    }

    /**
     * Verifica se o produto tem ao menos uma cor cadastrada.
     */
    public boolean hasCores(int produtoId) throws SQLException {
        String sql = "SELECT 1 FROM produto_cores WHERE produto_id = ? LIMIT 1";
        Connection conn = dbManager.getConnection();
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, produtoId);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next();
            }
        }
    }

    /**
     * Verifica se uma subcategoria específica possui ao menos uma cor vinculada.
     */
    public boolean hasCoresNaSubcategoria(int subcategoriaId) throws SQLException {
        String sql = "SELECT 1 FROM produto_cores WHERE subcategoria_id = ? LIMIT 1";
        Connection conn = dbManager.getConnection();
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, subcategoriaId);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next();
            }
        }
    }

    /**
     * Retorna o conjunto de IDs de subcategorias de um produto que possuem cores
     * vinculadas.
     */
    public Set<Integer> getSubcategoriaIdsComCores(int produtoId) throws SQLException {
        Set<Integer> ids = new HashSet<>();
        String sql = "SELECT DISTINCT subcategoria_id FROM produto_cores WHERE produto_id = ? AND subcategoria_id IS NOT NULL";
        Connection conn = dbManager.getConnection();
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, produtoId);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    ids.add(rs.getInt("subcategoria_id"));
                }
            }
        }
        return ids;
    }

    /**
     * Retorna um mapa contendo produto_id -> lista de ProdutoCor para otimização de
     * relatórios em lote.
     */
    public Map<Integer, List<ProdutoCor>> getAllCoresAgrupadas() throws SQLException {
        Map<Integer, List<ProdutoCor>> mapa = new HashMap<>();
        String sql = """
                SELECT pc.id, pc.produto_id, pc.subcategoria_id, ps.nome_subcategoria, pc.nome_cor, pc.quantidade,
                       pc.limite_estoque_bom, pc.limite_estoque_baixo, pc.limite_estoque_ruim
                FROM produto_cores pc
                LEFT JOIN produto_subcategorias ps ON ps.id = pc.subcategoria_id
                ORDER BY pc.nome_cor ASC, ps.nome_subcategoria ASC
                """;
        Connection conn = dbManager.getConnection();
        try (Statement stmt = conn.createStatement();
                ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                int pId = rs.getInt("produto_id");
                mapa.computeIfAbsent(pId, k -> new ArrayList<>()).add(mapRow(rs));
            }
        }
        return mapa;
    }

    /**
     * Atualiza os limites individuais de estoque (Verde / Laranja / Vermelho) de uma cor específica.
     * Passar valores {@code null} faz a cor voltar a herdar os limites do produto / padrão global.
     */
    public boolean updateLimitesEstoque(int corId, Integer limiteBom, Integer limiteBaixo, Integer limiteRuim)
            throws SQLException {
        String sql = """
                UPDATE produto_cores
                SET limite_estoque_bom = ?,
                    limite_estoque_baixo = ?,
                    limite_estoque_ruim = ?,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = ?
                """;
        Connection conn = dbManager.getConnection();
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            if (limiteBom != null) {
                stmt.setInt(1, Math.max(0, limiteBom));
            } else {
                stmt.setNull(1, Types.INTEGER);
            }
            if (limiteBaixo != null) {
                stmt.setInt(2, Math.max(0, limiteBaixo));
            } else {
                stmt.setNull(2, Types.INTEGER);
            }
            if (limiteRuim != null) {
                stmt.setInt(3, Math.max(0, limiteRuim));
            } else {
                stmt.setNull(3, Types.INTEGER);
            }
            stmt.setInt(4, corId);
            return stmt.executeUpdate() > 0;
        }
    }

    /**
     * Remove os limites individuais de todas as cores para que todas voltem a seguir o padrão.
     */
    public int limparLimitesPersonalizadosTodasCores() throws SQLException {
        String sql = """
                UPDATE produto_cores
                SET limite_estoque_bom = NULL,
                    limite_estoque_baixo = NULL,
                    limite_estoque_ruim = NULL,
                    updated_at = CURRENT_TIMESTAMP
                WHERE limite_estoque_bom IS NOT NULL OR limite_estoque_baixo IS NOT NULL OR limite_estoque_ruim IS NOT NULL
                """;
        Connection conn = dbManager.getConnection();
        try (Statement stmt = conn.createStatement()) {
            return stmt.executeUpdate(sql);
        }
    }

    /**
     * Retorna a quantidade de cores que possuem limites individuais personalizados.
     */
    public int countCoresComLimitePersonalizado() throws SQLException {
        String sql = """
                SELECT COUNT(*) FROM produto_cores
                WHERE limite_estoque_bom IS NOT NULL OR limite_estoque_baixo IS NOT NULL OR limite_estoque_ruim IS NOT NULL
                """;
        Connection conn = dbManager.getConnection();
        try (Statement stmt = conn.createStatement();
                ResultSet rs = stmt.executeQuery(sql)) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    private void registrarHistoricoCor(int produtoId, String nomeCor, int anterior, int novo, String motivo,
            String responsavel) {
        String sql = """
                    INSERT INTO historico_estoque (produto_id, tipo, quantidade_alterada, quantidade_anterior, quantidade_nova, motivo, responsavel)
                    VALUES (?, ?, ?, ?, ?, ?, ?);
                """;
        int diff = novo - anterior;
        String tipo = diff > 0 ? "ENTRADA" : (diff < 0 ? "SAIDA" : "AJUSTE");
        String motivoFinal = (motivo != null && !motivo.trim().isEmpty()) ? motivo.trim()
                : "Modificação de estoque [" + nomeCor + "]";
        String resp = (responsavel != null && !responsavel.trim().isEmpty()) ? responsavel : "Não informado";

        Connection conn = dbManager.getConnection();
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, produtoId);
            stmt.setString(2, tipo);
            stmt.setInt(3, diff);
            stmt.setInt(4, anterior);
            stmt.setInt(5, novo);
            stmt.setString(6, motivoFinal);
            stmt.setString(7, resp);
            stmt.executeUpdate();
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Falha ao registrar histórico para a cor " + nomeCor, e);
        }
    }
}
