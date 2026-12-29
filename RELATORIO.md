# Relatório — AnvilDisenchant 1.0.0

## Motivo
Pedido administrativo do SMP LagLegal (Paper 26.3-278): ao cair uma bigorna sobre uma ferramenta encantada e livros comuns no chão, remover os encantamentos da ferramenta e colocá-los em **livros separados**.

## Pesquisa de soluções existentes
| Solução | Mechanismo | Compatibilidade Paper 26.3 | Veredito |
|---|---|---|---|
| **Dis-Enchanting** (FabioCostaFTW, Spigot 118294 / CurseForge) | Bigorna caindo, 1 livro por encanto | Carrega, mas **duplica itens** em teste isolado; não consome livros comuns; sem update desde 2024 | Rejeitado (risco de duplicação no SMP) |
| **Disenchantment** (H7KZ, MIT, v6.6.1) | GUI da bigorna (item + livro), depois `shatter` | Sim, testado em 26.3 | Alternativa válida, mas mecânica diferente |
| **Anvil Disenchant** / **Disenchant Anvil** (Modrinth) | Bigorna caindo sobre obsidiana + livros | Fabric/Forge/NeoForge — **incompatível com Paper** | Não utilizável |
| Datapacks antigos (*Enchantements Splitter*, *119 Disenchant*, *Disenchanting Book*) | Bigorna/livro customizado | 1.20–1.21.x, NBT de encantos antigo | Exigeriam adaptação |

Decisão do administrador: **criar plugin próprio e publicar no GitHub antes de aprovar instalação em produção**.

## Implementação
- `AnvilDisenchant.java` — listener único de `EntityChangeBlockEvent` para `FallingBlock` de bigorna (`ANVIL`, `CHIPPED_ANVIL`, `DAMAGED_ANVIL`).
- Guarda por UUID da entidade de bigorna: no máximo 1 operação por bigorna e limpeza periódica do mapa.
- Busca de `Item` entities ao redor do bloco de impacto (`radius`, `vertical-radius`).
- Consome exatamente 1 `Material.BOOK` por encantamento extraído e entrega `Material.ENCHANTED_BOOK` com `DataComponentTypes.STORED_ENCHANTMENTS`.
- Itens comuns: remove encantamento via `ItemMeta#removeEnchant` e grava com `Item#setItemStack`.
- Livros encantados: remove via data component e `unsetData(ENCHANTMENTS)` para não deixar encantamentos fantasmas no Paper 26.3.
- Opcional: piso obrigatório, extrair maldições, zerar repair cost, som, divisão de livros encantados.
- Comandos admin: `/anvildisenchant reload|status` (`anvildisenchant.admin`).

## Testes isolados (Paper 26.3-278, mundo limpo, sem tocar em produção)
1. **Picareta de diamante com Efficiency V + Unbreaking III + Fortune III + 3 livros comuns + bigorna caindo**
   → Resultado: **1 picareta limpa + 3 livros encantados (1 encanto cada) + 0 livros comuns restantes**. Sem duplicação.
2. **Livro encantado com 3 encantos + 2 livros comuns + bigorna caindo**
   → Resultado: **livro original com 1 encanto (Unbreaking III) + 2 livros novos (Efficiency V, Fortune III) + 0 livros comuns restantes**. Sem encantamento fantasma no componente legado, sem duplicação.

Nenhum erro/exceção no log do servidor de teste.

## Status
- [x] Código-fonte, `config.yml`, `plugin.yml`, `build.ps1`, `README.md`
- [x] Build `build/AnvilDisenchant-1.0.0.jar`
- [x] Testes funcionais isolados no Paper 26.3
- [x] Publicação no GitHub (`KATOmaker/AnvilDisenchant`) + release `v1.0.0`
- [ ] **Aguardando aprovação para instalar em produção**
