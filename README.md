# AnvilDisenchant

Plugin para **Paper 26.3+** (Java 21+) que remove encantamentos de itens usando uma **bigorna caindo**, colocando **cada encantamento em um livro encantado separado** e consumindo **1 livro comum por encantamento extraído**.

Sem NMS, sem reflexão, sem dependências externas — apenas a API Bukkit/Paper.

## Como usar

1. Jogue no chão a ferramenta / arma / armadura encantada.
2. Jogue livros comuns (`Book`) ao lado — **1 livro para cada encantamento** que quer recuperar.
3. Solte uma **bigorna** de cima para cair sobre os itens.

Resultado:
- Cada encantamento extraído vai para um **livro encantado individual** (substituindo um livro comum).
- O item original permanece no chão **sem os encantamentos extraídos**.
- Maldições (`Binding Curse`, `Vanishing Curse`) permanecem no item por padrão.
- Se houver menos livros do que encantamentos, apenas os primeiros encantamentos são extraídos (1 por livro disponível), sem duplicar nada.
- Também funciona para **dividir livros encantados** com múltiplos encantamentos (`allow-enchanted-book-splitting: true`).

> A bigorna pode se quebrar ao cair de uma altura maior, como no comportamento vanilla. Isso não afeta a extração.

## Instalação

1. Baixe `AnvilDisenchant-1.0.0.jar` da aba [Releases](../../releases).
2. Copie para `plugins/` do servidor Paper 26.3+.
3. Reinicie o servidor. `config.yml` será gerado automaticamente.

## Configuração (`plugins/AnvilDisenchant/config.yml`)

| Opção | Padrão | Descrição |
|---|---|---|
| `radius` | `1.5` | Raio horizontal de busca ao redor do impacto |
| `vertical-radius` | `1.0` | Altura da caixa de busca |
| `required-floor-block` | `""` | Restringe a um piso específico (ex.: `OBSIDIAN`); vazio = qualquer piso |
| `extract-curses` | `false` | Extrair também maldições |
| `reset-repair-cost` | `true` | Zerar o custo de reparo do item após a extração |
| `allow-enchanted-book-splitting` | `true` | Permitir dividir livros encantados |
| `play-sound` | `true` | Som ao concluir a extração |

## Comandos

| Comando | Permissão | Descrição |
|---|---|---|
| `/anvildisenchant reload` | `anvildisenchant.admin` (op) | Recarrega `config.yml` |
| `/anvildisenchant status` | `anvildisenchant.admin` (op) | Mostra as definições ativas |

## Proteções contra duplicação

- Cada entidade de bigorna caída é processada **no máximo uma vez** (guarda por UUID), mesmo que o Paper dispare `EntityChangeBlockEvent` múltiplas vezes no mesmo impacto.
- Exatamente **1 livro comum é consumido por livro encantado produzido**: pilhas de livros são decrementadas e o livro encantado é droppado ao lado; um item com 1 livro é substituído pelo livro encantado.
- O item de origem tem seu componente de encantamentos atualizado e gravado de volta na entidade (`Item#setItemStack`), sem cópias.
- Para livros encantados, usa-se `DataComponentTypes.STORED_ENCHANTMENTS` e `unsetData(ENCHANTMENTS)`, evitando que o componente legado mantenha encantamentos fantasmas no Paper 26.3.

## Build

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\build.ps1
```

Requer o JDK 25 e a pasta do servidor Paper 26.3 em `E:\LLSMP\LagLegal\server` para o classpath de compilação (ajuste `$server` em `build.ps1` se necessário).
