# ADR 0003 — O vidro da janela no macOS: transparência e desfoque ajustáveis

**Estado:** aceite · **Data:** 2026-10-09

## Contexto

A 2.2.0 (ADR 0002, "Translucidez") pôs o vidro do sistema só no rail e na barra de título, com um
`NSVisualEffectView` de desfoque fixo. O pedido seguinte é o vidro na janela toda, com a
transparência e o desfoque ajustáveis nas Definições. Os cartões, os gráficos e o texto têm de
continuar legíveis (WCAG AA) em claro e em escuro.

O `NSVisualEffectView` não tem raio de desfoque. As opções:

1. **Uma tinta de alfa variável sobre o material, e a escolha do material para o "desfoque".** Os
   materiais mudam a cor e a vibrância, não o raio: o "desfoque" seria só de nome.
2. **`CGSSetWindowBackgroundBlurRadius` numa janela transparente.** É privada (SkyLight, exportada
   pela CoreGraphics), mas dá um raio real, que muda em tempo real. O iTerm2 e o kitty usam-na há
   anos.
3. **Desfocar no Compose (`RenderEffect`).** O Compose não vê o que está por trás da janela; só com
   capturas do ecrã, que pedem a permissão de gravação. Fica de fora.

## Decisão

A opção 2, com a 1 como recurso:

- **O desfoque:** o `Translucency` (`:apple`) procura as duas funções (`CGSMainConnectionID` e
  `CGSSetWindowBackgroundBlurRadius`) com `dlopen`/`dlsym`. O nível 0–100 dá um raio de 0 a 64 (os
  materiais do sistema andam pelos 30).
- **Sem a API privada:** se faltar alguma das funções, a janela volta ao `NSVisualEffectView` da
  2.2.0, de desfoque fixo, e as Definições escondem o nível do desfoque (`WindowGlass.FixedBlur`).
- **A transparência:** a raiz do Compose limpa o fundo e pinta a superfície do tema com um alfa
  (`glassAlpha`). O nível 0 é opaco. O 100 é o alfa mais baixo com que o texto que fica no vidro
  (títulos, o rail, a barra de cima) mantém 4,5:1 sobre um fundo branco ou preto: o pior caso, sem
  contar com o desfoque. O `glassFloor` calcula esse mínimo para cada esquema:

  | Tema | Claro | Escuro |
  |---|---|---|
  | Original | 0,72 | 0,73 |
  | Paletas (Teal, Red, DeepOrange, BlueGray, Purple) | 0,86 | 0,87 |

  O primary no vidro (os ícones de ligação e da nuvem) mantém 3:1 no tema original. Nos temas de
  paleta fica abaixo disso já na superfície opaca (ver `ThemeSpec`), e por isso não entra no
  mínimo: se entrasse, os temas de paleta claros quase não teriam transparência.
- **Os cartões, os gráficos e as tabelas** mantêm as superfícies opacas.
- **Com o alfa perto de 0,** o macOS desenha a sombra da janela à volta de cada letra. É mais uma
  razão para o mínimo.
- **Por omissão:** ligado, transparência 50 e desfoque 50 (raio 32, perto do material da 2.2.0).
- **Ao vivo:** enquanto as Definições estão abertas, a janela mostra o vidro do formulário
  (`ShellViewModel.previewTranslucency`). Sair sem guardar volta ao vidro guardado.
- **"Reduzir transparência" e a aparência** funcionam como na 2.2.0: a janela fica opaca e o vidro
  segue o claro ou o escuro da app.
- **A vista Compose fica sempre dentro de um contentor.** Como content view da janela, o Skiko não
  sabia que ela crescia quando a barra de título passava por cima, e o desenho ficava 28 pt abaixo.
  Como subvista, o aviso chega.
- **Sem migração.** Os níveis cabem na coluna `translucency` (INTEGER) que a 2.2.0 criou só para o
  interruptor:
  - 0 e 1 são desligado e ligado com os níveis por omissão, como a 2.2.0 escreve;
  - a partir de 2, o valor é `2 + ligado + 2 × (transparência + 101 × desfoque)`.

  A base fica em v15, por isso a 2.2.0 continua a abri-la. Lê qualquer valor diferente de 0 como
  ligado.

## Capturas e medições sem tocar na base real

- **O `KODELINE_SNAPSHOT` mostra o desfoque.** Põe por trás da janela outra, sem moldura, com
  `/System/Library/Desktop Pictures/Sonoma.heic`, e capta o que está no ecrã nesse retângulo. A
  captura sai com o desfoque do window server e sem as janelas das outras apps.
- **`KODELINE_SNAPSHOT_HEIGHT=<pontos>`** aumenta a janela, para mostrar o fim das Definições.
- **`CFFIXED_USER_HOME=<pasta>`** faz o `NSHomeDirectory` (e por isso a app nativa) usar
  `<pasta>/.kodeline` em vez da base real. O `HOME` não chega. As capturas e as medições desta
  versão correram sobre uma cópia da base de demonstração.

## Medições

Builds de release, neste Mac, sobre a base de demonstração (`CFFIXED_USER_HOME`), com o vidro ligado
nos valores por omissão. "A frio" é o primeiro arranque de uma cópia acabada de assinar; "a quente" é
a mediana de cinco arranques alternados entre as duas versões.

| | 2.2.0 (vidro no rail) | 2.3.0 (vidro na janela, desfoque 50) |
|---|---|---|
| Primeira janela, a frio | 0,94–0,97 s | 0,75–1,16 s |
| Primeira janela, a quente | 0,25 s | 0,23 s |
| Memória (RSS aos 10 s) | 105–117 MB | 104–115 MB |
| `.app` / instalador | 57 MB / 21 MB | 57 MB / 21 MB |

As diferenças estão dentro do ruído: o vidro aplica-se depois de a janela aparecer, e o desfoque é
do window server, fora do processo.

## Consequências

- **A app depende de uma API privada.** Se ela desaparecer, há recurso (o desfoque fixo da 2.2.0),
  mas o nível do desfoque deixa de existir. Ver as capturas a cada versão do macOS.
- **A transparência máxima é modesta** (28% do fundo no tema original, 13–14% nos de paleta). É o
  preço do AA sobre qualquer fundo. Com o desfoque, o efeito vê-se melhor do que os números dizem.
- **O pior caso não conta com o desfoque.** Um fundo desfocado é mais uniforme, por isso o mínimo
  é conservador.
