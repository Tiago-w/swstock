package com.swstock.model;

import java.util.Objects;

/**
 * Entidade que representa uma variação de cor e seu estoque individual para um produto,
 * podendo estar vinculada a uma subcategoria específica do produto.
 */
public class ProdutoCor {

    private Integer id;
    private Integer produtoId;
    private Integer subcategoriaId;
    private String nomeSubcategoria;
    private String nomeCor;
    private Integer quantidade;
    private Integer limiteEstoqueBom;
    private Integer limiteEstoqueBaixo;
    private Integer limiteEstoqueRuim;

    public ProdutoCor() {
        this.quantidade = 0;
    }

    public ProdutoCor(Integer id, Integer produtoId, String nomeCor, Integer quantidade) {
        this(id, produtoId, null, null, nomeCor, quantidade);
    }

    public ProdutoCor(Integer id, Integer produtoId, Integer subcategoriaId, String nomeCor, Integer quantidade) {
        this(id, produtoId, subcategoriaId, null, nomeCor, quantidade);
    }

    public ProdutoCor(Integer id, Integer produtoId, Integer subcategoriaId, String nomeSubcategoria, String nomeCor, Integer quantidade) {
        this.id = id;
        this.produtoId = produtoId;
        this.subcategoriaId = subcategoriaId;
        this.nomeSubcategoria = (nomeSubcategoria != null && !nomeSubcategoria.trim().isEmpty())
                ? nomeSubcategoria.trim()
                : null;
        this.nomeCor = nomeCor != null ? nomeCor.trim() : "";
        this.quantidade = quantidade != null ? quantidade : 0;
    }

    public ProdutoCor(Integer produtoId, String nomeCor, Integer quantidade) {
        this(null, produtoId, null, null, nomeCor, quantidade);
    }

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public Integer getProdutoId() {
        return produtoId;
    }

    public void setProdutoId(Integer produtoId) {
        this.produtoId = produtoId;
    }

    public Integer getSubcategoriaId() {
        return subcategoriaId;
    }

    public void setSubcategoriaId(Integer subcategoriaId) {
        this.subcategoriaId = subcategoriaId;
    }

    public String getNomeSubcategoria() {
        return nomeSubcategoria;
    }

    public void setNomeSubcategoria(String nomeSubcategoria) {
        this.nomeSubcategoria = (nomeSubcategoria != null && !nomeSubcategoria.trim().isEmpty())
                ? nomeSubcategoria.trim()
                : null;
    }

    public String getNomeCor() {
        return nomeCor;
    }

    public void setNomeCor(String nomeCor) {
        this.nomeCor = nomeCor != null ? nomeCor.trim() : "";
    }

    public Integer getQuantidade() {
        return quantidade;
    }

    public void setQuantidade(Integer quantidade) {
        this.quantidade = quantidade != null ? quantidade : 0;
    }

    public Integer getLimiteEstoqueBom() {
        return limiteEstoqueBom;
    }

    public void setLimiteEstoqueBom(Integer limiteEstoqueBom) {
        this.limiteEstoqueBom = limiteEstoqueBom;
    }

    public Integer getLimiteEstoqueBaixo() {
        return limiteEstoqueBaixo;
    }

    public void setLimiteEstoqueBaixo(Integer limiteEstoqueBaixo) {
        this.limiteEstoqueBaixo = limiteEstoqueBaixo;
    }

    public Integer getLimiteEstoqueRuim() {
        return limiteEstoqueRuim;
    }

    public void setLimiteEstoqueRuim(Integer limiteEstoqueRuim) {
        this.limiteEstoqueRuim = limiteEstoqueRuim;
    }

    public boolean hasLimiteEstoquePersonalizado() {
        return limiteEstoqueBom != null || limiteEstoqueBaixo != null || limiteEstoqueRuim != null;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        ProdutoCor that = (ProdutoCor) o;
        if (this.id != null && that.id != null) {
            return Objects.equals(this.id, that.id);
        }
        return Objects.equals(produtoId, that.produtoId)
                && Objects.equals(subcategoriaId, that.subcategoriaId)
                && Objects.equals(nomeCor != null ? nomeCor.toUpperCase() : null,
                                  that.nomeCor != null ? that.nomeCor.toUpperCase() : null);
    }

    @Override
    public int hashCode() {
        if (id != null) {
            return Objects.hash(id);
        }
        return Objects.hash(produtoId, subcategoriaId, nomeCor != null ? nomeCor.toUpperCase() : null);
    }

    @Override
    public String toString() {
        if (nomeSubcategoria != null && !nomeSubcategoria.isBlank()) {
            return nomeCor + " — " + nomeSubcategoria + " (" + quantidade + " un.)";
        }
        return nomeCor + " (" + quantidade + " un.)";
    }
}
