package com.swstock.database;

import com.swstock.model.HistoricoEstoque;
import com.swstock.model.Produto;

import java.sql.*;
import java.util.*;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Data Access Object (DAO) para a entidade Produto.
 * Contém operações de CRUD, buscas textuais, filtros por localização, grupo,
 * cálculo de ocupação para o Mapa 2D e operações atômicas com UPSERT e Histórico.
 */
public class ProdutoDAO {

    private static final Logger LOGGER = Logger.getLogger(ProdutoDAO.class.getName());
    private final DatabaseManager databaseManager;

    public ProdutoDAO() {
        this(DatabaseManager.getInstance());
    }

    public ProdutoDAO(DatabaseManager databaseManager) {
        this.databaseManager = databaseManager;
    }

    public DatabaseManager getDatabaseManager() {
        return databaseManager;
    }

    private Connection getConnection() {
        return databaseManager.getConnection();
    }

    /**
     * Insere um novo produto na base.
     */
    public Produto insert(Produto produto) throws SQLException {
        String sql = """
            INSERT INTO produtos (nome, grupo, precoVista, precoPrazo, codigoLoja, localizacao, quantidade, urlImagem, descricaoBreve, subcategoria, tem_subcategorias, limite_estoque_bom, limite_estoque_baixo, limite_estoque_ruim)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?);
            """;

        try (PreparedStatement stmt = getConnection().prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            setStatementParameters(stmt, produto);
            stmt.executeUpdate();

            try (ResultSet rs = stmt.getGeneratedKeys()) {
                if (rs.next()) {
                    produto.setId(rs.getInt(1));
                }
            }
            return produto;
        }
    }

    /**
     * Atualiza um produto existente por ID.
     */
    public boolean update(Produto produto, String responsavel, String motivo) throws SQLException {
        if (produto.getId() == null) {
            throw new IllegalArgumentException("Produto deve possuir ID para ser atualizado.");
        }

        Produto anterior = findById(produto.getId());
        int qtdAnterior = anterior != null && anterior.getQuantidade() != null ? anterior.getQuantidade() : 0;
        int qtdNova = produto.getQuantidade() != null ? produto.getQuantidade() : 0;
        int diferenca = qtdNova - qtdAnterior;

        String sql = """
            UPDATE produtos
            SET nome = ?, grupo = ?, precoVista = ?, precoPrazo = ?, codigoLoja = ?,
                localizacao = ?, quantidade = ?, urlImagem = ?, descricaoBreve = ?, subcategoria = ?,
                tem_subcategorias = ?, limite_estoque_bom = ?, limite_estoque_baixo = ?, limite_estoque_ruim = ?, updated_at = CURRENT_TIMESTAMP
            WHERE id = ?;
            """;

        try (PreparedStatement stmt = getConnection().prepareStatement(sql)) {
            setStatementParameters(stmt, produto);
            stmt.setInt(15, produto.getId());
            boolean ok = stmt.executeUpdate() > 0;

            if (ok && diferenca != 0 && !"SEM_HISTORICO".equals(motivo)) {
                String tipo = diferenca > 0 ? "ENTRADA" : "SAIDA";
                String motivoReal = (motivo != null && !motivo.trim().isEmpty() && !motivo.equals("Edição Geral de Cadastro")) ? motivo : "Modificação de estoque";
                String resp = (responsavel != null && !responsavel.trim().isEmpty()) ? responsavel : "Não informado";
                HistoricoEstoque historico = new HistoricoEstoque(
                        produto.getId(),
                        tipo,
                        diferenca,
                        qtdAnterior,
                        qtdNova,
                        motivoReal,
                        resp
                );
                new HistoricoEstoqueDAO(databaseManager).insert(historico);
            }
            return ok;
        }
    }

    public boolean update(Produto produto) throws SQLException {
        return update(produto, "Não informado", "Modificação de estoque");
    }

    public boolean updateSemHistorico(Produto produto) throws SQLException {
        return update(produto, "Sistema", "SEM_HISTORICO");
    }

    /**
     * Executa UPSERT baseado no `codigoLoja`.
     */
    public Produto upsert(Produto produto) throws SQLException {
        String sql = """
            INSERT INTO produtos (nome, grupo, precoVista, precoPrazo, codigoLoja, localizacao, quantidade, urlImagem, descricaoBreve, subcategoria, tem_subcategorias, limite_estoque_bom, limite_estoque_baixo, limite_estoque_ruim)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(codigoLoja) DO UPDATE SET
                nome = excluded.nome,
                grupo = excluded.grupo,
                precoVista = excluded.precoVista,
                precoPrazo = excluded.precoPrazo,
                subcategoria = CASE 
                    WHEN excluded.subcategoria IS NOT NULL AND TRIM(excluded.subcategoria) != '' THEN excluded.subcategoria 
                    ELSE produtos.subcategoria 
                END,
                tem_subcategorias = CASE 
                    WHEN excluded.tem_subcategorias = 1 THEN 1 
                    ELSE produtos.tem_subcategorias 
                END,
                localizacao = CASE 
                    WHEN produtos.localizacao IS NOT NULL AND TRIM(produtos.localizacao) != '' THEN produtos.localizacao 
                    ELSE excluded.localizacao 
                END,
                quantidade = produtos.quantidade,
                limite_estoque_bom = CASE
                    WHEN excluded.limite_estoque_bom IS NOT NULL THEN excluded.limite_estoque_bom
                    ELSE produtos.limite_estoque_bom
                END,
                limite_estoque_baixo = CASE
                    WHEN excluded.limite_estoque_baixo IS NOT NULL THEN excluded.limite_estoque_baixo
                    ELSE produtos.limite_estoque_baixo
                END,
                limite_estoque_ruim = CASE
                    WHEN excluded.limite_estoque_ruim IS NOT NULL THEN excluded.limite_estoque_ruim
                    ELSE produtos.limite_estoque_ruim
                END,
                urlImagem = CASE 
                    WHEN excluded.urlImagem IS NOT NULL AND TRIM(excluded.urlImagem) != '' THEN excluded.urlImagem 
                    ELSE produtos.urlImagem 
                END,
                descricaoBreve = CASE 
                    WHEN excluded.descricaoBreve IS NOT NULL AND TRIM(excluded.descricaoBreve) != '' THEN excluded.descricaoBreve 
                    ELSE produtos.descricaoBreve 
                END,
                updated_at = CURRENT_TIMESTAMP;
            """;

        try (PreparedStatement stmt = getConnection().prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            setStatementParameters(stmt, produto);
            stmt.executeUpdate();

            try (ResultSet rs = stmt.getGeneratedKeys()) {
                if (rs.next()) {
                    produto.setId(rs.getInt(1));
                } else {
                    Produto existente = findByCodigoLoja(produto.getCodigoLoja());
                    if (existente != null) {
                        produto.setId(existente.getId());
                    }
                }
            }
            return produto;
        }
    }

    /**
     * Importação em lote (Batch) com UPSERT dentro de uma única transação.
     */
    public int batchUpsert(List<Produto> produtos) throws SQLException {
        String sql = """
            INSERT INTO produtos (nome, grupo, precoVista, precoPrazo, codigoLoja, localizacao, quantidade, urlImagem, descricaoBreve, subcategoria, tem_subcategorias, limite_estoque_bom, limite_estoque_baixo, limite_estoque_ruim)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(codigoLoja) DO UPDATE SET
                nome = excluded.nome,
                grupo = excluded.grupo,
                precoVista = excluded.precoVista,
                precoPrazo = excluded.precoPrazo,
                subcategoria = CASE 
                    WHEN excluded.subcategoria IS NOT NULL AND TRIM(excluded.subcategoria) != '' THEN excluded.subcategoria 
                    ELSE produtos.subcategoria 
                END,
                tem_subcategorias = CASE 
                    WHEN excluded.tem_subcategorias = 1 THEN 1 
                    ELSE produtos.tem_subcategorias 
                END,
                localizacao = CASE 
                    WHEN produtos.localizacao IS NOT NULL AND TRIM(produtos.localizacao) != '' THEN produtos.localizacao 
                    ELSE excluded.localizacao 
                END,
                quantidade = produtos.quantidade,
                limite_estoque_bom = CASE
                    WHEN excluded.limite_estoque_bom IS NOT NULL THEN excluded.limite_estoque_bom
                    ELSE produtos.limite_estoque_bom
                END,
                limite_estoque_baixo = CASE
                    WHEN excluded.limite_estoque_baixo IS NOT NULL THEN excluded.limite_estoque_baixo
                    ELSE produtos.limite_estoque_baixo
                END,
                limite_estoque_ruim = CASE
                    WHEN excluded.limite_estoque_ruim IS NOT NULL THEN excluded.limite_estoque_ruim
                    ELSE produtos.limite_estoque_ruim
                END,
                urlImagem = CASE 
                    WHEN excluded.urlImagem IS NOT NULL AND TRIM(excluded.urlImagem) != '' THEN excluded.urlImagem 
                    ELSE produtos.urlImagem 
                END,
                descricaoBreve = CASE 
                    WHEN excluded.descricaoBreve IS NOT NULL AND TRIM(excluded.descricaoBreve) != '' THEN excluded.descricaoBreve 
                    ELSE produtos.descricaoBreve 
                END,
                updated_at = CURRENT_TIMESTAMP;
            """;

        Connection conn = getConnection();
        boolean originalAutoCommit = conn.getAutoCommit();
        int affected = 0;

        try {
            conn.setAutoCommit(false);
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                for (Produto p : produtos) {
                    setStatementParameters(stmt, p);
                    stmt.addBatch();
                }
                int[] results = stmt.executeBatch();
                affected = results.length;
                conn.commit();
            }
        } catch (SQLException e) {
            conn.rollback();
            LOGGER.log(Level.SEVERE, "Erro durante batch UPSERT, rollback realizado.", e);
            throw e;
        } finally {
            conn.setAutoCommit(originalAutoCommit);
        }
        return affected;
    }

    /**
     * Atualização de quantidade no banco com registro no histórico e identificação do responsável.
     */
    public boolean updateQuantidade(int id, int novaQuantidade, String motivo, String responsavel) throws SQLException {
        if (novaQuantidade < 0) {
            novaQuantidade = 0;
        }

        Produto anterior = findById(id);
        int qtdAnterior = anterior != null && anterior.getQuantidade() != null ? anterior.getQuantidade() : 0;
        int diferenca = novaQuantidade - qtdAnterior;

        String sql = "UPDATE produtos SET quantidade = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?;";
        try (PreparedStatement stmt = getConnection().prepareStatement(sql)) {
            stmt.setInt(1, novaQuantidade);
            stmt.setInt(2, id);
            boolean ok = stmt.executeUpdate() > 0;

            if (ok && diferenca != 0 && !"SEM_HISTORICO".equals(motivo)) {
                String tipo = diferenca > 0 ? "ENTRADA" : "SAIDA";
                if (motivo == null || motivo.trim().isEmpty()) {
                    motivo = "Modificação de estoque";
                }
                String resp = (responsavel != null && !responsavel.trim().isEmpty()) ? responsavel : "Não informado";
                HistoricoEstoque historico = new HistoricoEstoque(
                        id,
                        tipo,
                        diferenca,
                        qtdAnterior,
                        novaQuantidade,
                        motivo,
                        resp
                );
                new HistoricoEstoqueDAO(databaseManager).insert(historico);
            }
            return ok;
        }
    }

    public boolean updateQuantidade(int id, int novaQuantidade, String motivo) throws SQLException {
        return updateQuantidade(id, novaQuantidade, motivo, "Não informado");
    }

    public boolean updateQuantidade(int id, int novaQuantidade) throws SQLException {
        return updateQuantidade(id, novaQuantidade, null, "Não informado");
    }

    public boolean updateQuantidadeSemHistorico(int id, int novaQuantidade) throws SQLException {
        return updateQuantidade(id, novaQuantidade, "SEM_HISTORICO", "Sistema");
    }

    /**
     * Exclusão por ID.
     */
    public boolean delete(int id) throws SQLException {
        String sql = "DELETE FROM produtos WHERE id = ?;";
        try (PreparedStatement stmt = getConnection().prepareStatement(sql)) {
            stmt.setInt(1, id);
            return stmt.executeUpdate() > 0;
        }
    }

    /**
     * Busca por ID.
     */
    public Produto findById(int id) throws SQLException {
        String sql = "SELECT * FROM produtos WHERE id = ?;";
        try (PreparedStatement stmt = getConnection().prepareStatement(sql)) {
            stmt.setInt(1, id);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return mapRow(rs);
                }
            }
        }
        return null;
    }

    /**
     * Busca por Código da Loja.
     */
    public Produto findByCodigoLoja(String codigoLoja) throws SQLException {
        String sql = "SELECT * FROM produtos WHERE codigoLoja = ?;";
        try (PreparedStatement stmt = getConnection().prepareStatement(sql)) {
            stmt.setString(1, codigoLoja);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return mapRow(rs);
                }
            }
        }
        return null;
    }

    /**
     * Retorna todos os produtos ordenados por nome.
     */
    public List<Produto> findAll() throws SQLException {
        String sql = "SELECT * FROM produtos ORDER BY nome ASC;";
        List<Produto> lista = new ArrayList<>();
        try (Statement stmt = getConnection().createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                lista.add(mapRow(rs));
            }
        }
        return lista;
    }

    /**
     * Filtro flexível por termo de busca e/ou localização.
     */
    public List<Produto> findByFilter(String termo, String localizacao) throws SQLException {
        StringBuilder sql = new StringBuilder("SELECT * FROM produtos WHERE 1=1 ");
        List<Object> params = new ArrayList<>();

        if (termo != null && !termo.trim().isEmpty()) {
            sql.append("AND (UNACCENT(nome) LIKE ? OR UNACCENT(codigoLoja) LIKE ? OR UNACCENT(grupo) LIKE ? OR UNACCENT(descricaoBreve) LIKE ?) ");
            String wild = "%" + DatabaseManager.unaccent(termo.trim()) + "%";
            params.add(wild);
            params.add(wild);
            params.add(wild);
            params.add(wild);
        }

        if (localizacao != null && !localizacao.trim().isEmpty() && !localizacao.equalsIgnoreCase("TODAS")) {
            sql.append("AND UPPER(TRIM(localizacao)) = ? ");
            params.add(localizacao.trim().toUpperCase());
        }

        sql.append("ORDER BY nome ASC;");

        List<Produto> lista = new ArrayList<>();
        try (PreparedStatement stmt = getConnection().prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) {
                stmt.setObject(i + 1, params.get(i));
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
     * Retorna contagem de produtos e soma de quantidades por localização para alimentar o Mapa 2D.
     */
    public Map<String, Integer> getLocationCounts() throws SQLException {
        String sql = """
            SELECT UPPER(TRIM(localizacao)) as loc, COUNT(*) as total_itens, SUM(quantidade) as total_qtd
            FROM produtos
            WHERE localizacao IS NOT NULL AND TRIM(localizacao) != ''
            GROUP BY UPPER(TRIM(localizacao));
            """;

        Map<String, Integer> mapa = new HashMap<>();
        try (Statement stmt = getConnection().createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                String loc = rs.getString("loc");
                int totalQtd = rs.getInt("total_qtd");
                mapa.put(loc, totalQtd);
            }
        }
        return mapa;
    }

    /**
     * Retorna todos os grupos/fabricantes cadastrados no banco de dados.
     */
    public List<String> getAllGrupos() throws SQLException {
        String sql = """
            SELECT DISTINCT UPPER(TRIM(grupo)) as g
            FROM produtos
            WHERE grupo IS NOT NULL AND TRIM(grupo) != ''
            ORDER BY g ASC;
            """;
        List<String> grupos = new ArrayList<>();
        try (Statement stmt = getConnection().createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                grupos.add(rs.getString("g"));
            }
        }
        return grupos;
    }

    /**
     * Retorna todas as localizações cadastradas.
     */
    public List<String> getAllLocations() throws SQLException {
        String sql = """
            SELECT DISTINCT UPPER(TRIM(localizacao)) as loc
            FROM produtos
            WHERE localizacao IS NOT NULL AND TRIM(localizacao) != ''
            ORDER BY loc ASC;
            """;
        List<String> locs = new ArrayList<>();
        try (Statement stmt = getConnection().createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                locs.add(rs.getString("loc"));
            }
        }
        return locs;
    }

    /**
     * Retorna produtos filtrados por grupo específico (ou todos se null/TODOS) com busca opcional.
     */
    public List<Produto> findByGrupo(String grupo, String termoBusca) throws SQLException {
        StringBuilder sql = new StringBuilder("SELECT * FROM produtos WHERE 1=1 ");
        List<Object> params = new ArrayList<>();

        if (grupo != null && !grupo.trim().isEmpty() && !grupo.toUpperCase().contains("TODOS") && !grupo.toUpperCase().contains("TODAS")) {
            sql.append("AND UPPER(TRIM(grupo)) = ? ");
            params.add(grupo.trim().toUpperCase());
        }

        if (termoBusca != null && !termoBusca.trim().isEmpty()) {
            sql.append("AND (UNACCENT(nome) LIKE ? OR UNACCENT(codigoLoja) LIKE ? OR UNACCENT(localizacao) LIKE ? OR UNACCENT(descricaoBreve) LIKE ?) ");
            String wild = "%" + DatabaseManager.unaccent(termoBusca.trim()) + "%";
            params.add(wild);
            params.add(wild);
            params.add(wild);
            params.add(wild);
        }

        sql.append("ORDER BY UPPER(TRIM(grupo)) ASC, nome ASC;");

        List<Produto> lista = new ArrayList<>();
        try (PreparedStatement stmt = getConnection().prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) {
                stmt.setObject(i + 1, params.get(i));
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
     * Retorna produtos filtrados por grupo e opcionalmente por subcategoria.
     * Caso subcategoria seja nula ou "TODAS", não bloqueia o levantamento.
     */
    public List<Produto> findByGrupoAndSubcategoria(String grupo, String subcategoria, String termoBusca) throws SQLException {
        StringBuilder sql = new StringBuilder("SELECT * FROM produtos WHERE 1=1 ");
        List<Object> params = new ArrayList<>();

        if (grupo != null && !grupo.trim().isEmpty() && !grupo.toUpperCase().contains("TODOS") && !grupo.toUpperCase().contains("TODAS")) {
            sql.append("AND UPPER(TRIM(grupo)) = ? ");
            params.add(grupo.trim().toUpperCase());
        }

        if (subcategoria != null && !subcategoria.trim().isEmpty() && !subcategoria.toUpperCase().contains("TODAS") && !subcategoria.toUpperCase().contains("TODOS")) {
            String subUpper = subcategoria.trim().toUpperCase();
            sql.append("AND (UPPER(TRIM(subcategoria)) = ? OR id IN (SELECT produto_id FROM produto_subcategorias WHERE UPPER(TRIM(nome_subcategoria)) = ?)) ");
            params.add(subUpper);
            params.add(subUpper);
        }

        if (termoBusca != null && !termoBusca.trim().isEmpty()) {
            sql.append("AND (UNACCENT(nome) LIKE ? OR UNACCENT(codigoLoja) LIKE ? OR UNACCENT(localizacao) LIKE ? OR UNACCENT(descricaoBreve) LIKE ?) ");
            String wild = "%" + DatabaseManager.unaccent(termoBusca.trim()) + "%";
            params.add(wild);
            params.add(wild);
            params.add(wild);
            params.add(wild);
        }

        sql.append("ORDER BY UPPER(TRIM(grupo)) ASC, nome ASC;");

        List<Produto> lista = new ArrayList<>();
        try (PreparedStatement stmt = getConnection().prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) {
                stmt.setObject(i + 1, params.get(i));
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
     * Retorna todas as subcategorias existentes (de produtos e variações de subcategorias),
     * filtradas opcionalmente pelo fabricante/grupo.
     */
    public List<String> getSubcategoriasByGrupo(String grupo) throws SQLException {
        Set<String> subcategorias = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        boolean filtrarGrupo = grupo != null && !grupo.trim().isEmpty() && !grupo.toUpperCase().contains("TODOS") && !grupo.toUpperCase().contains("TODAS");

        // 1. Da tabela produtos
        String sqlProdutos = "SELECT DISTINCT UPPER(TRIM(subcategoria)) as sub FROM produtos WHERE subcategoria IS NOT NULL AND TRIM(subcategoria) != ''";
        if (filtrarGrupo) {
            sqlProdutos += " AND UPPER(TRIM(grupo)) = ?";
        }
        try (PreparedStatement stmt = getConnection().prepareStatement(sqlProdutos)) {
            if (filtrarGrupo) {
                stmt.setString(1, grupo.trim().toUpperCase());
            }
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    String s = rs.getString("sub");
                    if (s != null && !s.trim().isEmpty()) {
                        subcategorias.add(s.trim());
                    }
                }
            }
        }

        // 2. Da tabela produto_subcategorias
        String sqlVariacoes = "SELECT DISTINCT UPPER(TRIM(ps.nome_subcategoria)) as sub FROM produto_subcategorias ps JOIN produtos p ON p.id = ps.produto_id WHERE ps.nome_subcategoria IS NOT NULL AND TRIM(ps.nome_subcategoria) != ''";
        if (filtrarGrupo) {
            sqlVariacoes += " AND UPPER(TRIM(p.grupo)) = ?";
        }
        try (PreparedStatement stmt = getConnection().prepareStatement(sqlVariacoes)) {
            if (filtrarGrupo) {
                stmt.setString(1, grupo.trim().toUpperCase());
            }
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    String s = rs.getString("sub");
                    if (s != null && !s.trim().isEmpty()) {
                        subcategorias.add(s.trim());
                    }
                }
            }
        }

        // 3. Da tabela catalogo_subcategorias (quando não filtra por grupo específico)
        if (!filtrarGrupo) {
            String sqlCat = "SELECT DISTINCT UPPER(TRIM(nome)) as sub FROM catalogo_subcategorias WHERE nome IS NOT NULL AND TRIM(nome) != ''";
            try (Statement stmtCat = getConnection().createStatement();
                 ResultSet rsCat = stmtCat.executeQuery(sqlCat)) {
                while (rsCat.next()) {
                    String s = rsCat.getString("sub");
                    if (s != null && !s.trim().isEmpty()) {
                        subcategorias.add(s.trim());
                    }
                }
            } catch (SQLException ignored) {}
        }

        return new ArrayList<>(subcategorias);
    }

    /**
     * Remove os limites personalizados de estoque de todos os produtos, fazendo com que todos voltem
     * a utilizar o padrão global configurado no sistema.
     */
    public int limparLimitesPersonalizadosTodosProdutos() throws SQLException {
        String sql = """
            UPDATE produtos
            SET limite_estoque_bom = NULL,
                limite_estoque_baixo = NULL,
                limite_estoque_ruim = NULL,
                updated_at = CURRENT_TIMESTAMP
            WHERE limite_estoque_bom IS NOT NULL OR limite_estoque_baixo IS NOT NULL OR limite_estoque_ruim IS NOT NULL;
            """;
        try (Statement stmt = getConnection().createStatement()) {
            return stmt.executeUpdate(sql);
        }
    }

    /**
     * Retorna a quantidade de produtos que possuem limites personalizados de cores de estoque.
     */
    public int countProdutosComLimitePersonalizado() throws SQLException {
        String sql = """
            SELECT COUNT(*) FROM produtos
            WHERE limite_estoque_bom IS NOT NULL OR limite_estoque_baixo IS NOT NULL OR limite_estoque_ruim IS NOT NULL;
            """;
        try (Statement stmt = getConnection().createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    private void setStatementParameters(PreparedStatement stmt, Produto p) throws SQLException {
        stmt.setString(1, p.getNome());
        stmt.setString(2, p.getGrupo() != null ? p.getGrupo() : "GERAL");
        stmt.setDouble(3, p.getPrecoVista() != null ? p.getPrecoVista() : 0.0);
        stmt.setDouble(4, p.getPrecoPrazo() != null ? p.getPrecoPrazo() : 0.0);
        stmt.setString(5, p.getCodigoLoja());
        stmt.setString(6, p.getLocalizacao());
        stmt.setInt(7, p.getQuantidade() != null ? p.getQuantidade() : 0);
        stmt.setString(8, p.getUrlImagem());
        stmt.setString(9, p.getDescricaoBreve());
        stmt.setString(10, p.getSubcategoria() != null ? p.getSubcategoria() : "");
        stmt.setInt(11, p.isTemSubcategorias() ? 1 : 0);
        if (p.getLimiteEstoqueBom() != null) {
            stmt.setInt(12, Math.max(0, p.getLimiteEstoqueBom()));
        } else {
            stmt.setNull(12, Types.INTEGER);
        }
        if (p.getLimiteEstoqueBaixo() != null) {
            stmt.setInt(13, Math.max(0, p.getLimiteEstoqueBaixo()));
        } else {
            stmt.setNull(13, Types.INTEGER);
        }
        if (p.getLimiteEstoqueRuim() != null) {
            stmt.setInt(14, Math.max(0, p.getLimiteEstoqueRuim()));
        } else {
            stmt.setNull(14, Types.INTEGER);
        }
    }

    private Produto mapRow(ResultSet rs) throws SQLException {
        String grupo = "GERAL";
        try {
            grupo = rs.getString("grupo");
            if (grupo == null || grupo.trim().isEmpty()) {
                grupo = "GERAL";
            }
        } catch (SQLException ignored) {}

        Produto p = new Produto(
            rs.getInt("id"),
            rs.getString("nome"),
            grupo,
            rs.getDouble("precoVista"),
            rs.getDouble("precoPrazo"),
            rs.getString("codigoLoja"),
            rs.getString("localizacao"),
            rs.getInt("quantidade"),
            rs.getString("urlImagem"),
            rs.getString("descricaoBreve")
        );
        try {
            p.setSubcategoria(rs.getString("subcategoria"));
        } catch (SQLException ignored) {}
        try {
            p.setTemSubcategorias(rs.getInt("tem_subcategorias") == 1);
        } catch (SQLException ignored) {}
        try {
            Object limBom = rs.getObject("limite_estoque_bom");
            if (limBom instanceof Number n) {
                p.setLimiteEstoqueBom(n.intValue());
            }
        } catch (SQLException ignored) {}
        try {
            Object limBaixo = rs.getObject("limite_estoque_baixo");
            if (limBaixo instanceof Number n) {
                p.setLimiteEstoqueBaixo(n.intValue());
            }
        } catch (SQLException ignored) {}
        try {
            Object limRuim = rs.getObject("limite_estoque_ruim");
            if (limRuim instanceof Number n) {
                p.setLimiteEstoqueRuim(n.intValue());
            }
        } catch (SQLException ignored) {}
        return p;
    }
}
