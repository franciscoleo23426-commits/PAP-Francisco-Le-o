# Bloqueador de Reels (Android)

App Android que bloqueia o conteúdo de vídeo curto com scroll infinito, sem bloquear o resto das apps.

| App | Bloqueado | Continua a funcionar |
|---|---|---|
| Instagram | Aba **Reels**; fazer scroll de um reel para o seguinte | Página inicial, Stories, mensagens, **reels que te enviam por mensagem** (vês esse reel e respondes) |
| YouTube | Aba **Shorts**; scroll de um Short para o seguinte | Vídeos normais, pesquisa, Shorts abertos por link |
| Facebook | Aba **Reels** | O resto da app |
| TikTok | A app inteira (opcional, pode ser desligado) | — |

## Como funciona
Usa um *Serviço de Acessibilidade* do Android que só observa estas apps:
- se a aba Reels/Shorts ficar selecionada, carrega automaticamente em "voltar";
- se abrires um reel (por ex. a partir de uma conversa), podes vê-lo, mas ao deslizar para o próximo a app volta atrás, para a conversa.

Não usa internet e não guarda nem envia dados.

## Obter o APK
O GitHub Actions compila a app automaticamente: separador **Actions** → "Compilar Bloqueador de Reels (APK)" → última execução → **Artifacts** → `BloqueadorReels-apk` (zip com o `.apk`).
Também se pode abrir a pasta `reels-blocker` no Android Studio e carregar em ▶.

## Instalar e ativar
1. Copia o `.apk` para o telemóvel e abre-o (permite "instalar apps desconhecidas" se pedir).
2. Abre a app **Bloqueador de Reels** → "Ativar bloqueio" → Apps instaladas → Bloqueador de Reels → Ativar.
3. Android 13+: se aparecer "Definição restrita", vai a Definições → Apps → Bloqueador de Reels → ⋮ → **Permitir definições restritas** e repete o passo 2.
4. Em alguns telemóveis (Xiaomi, Samsung, Huawei) desativa a otimização de bateria para a app, para o sistema não desligar o serviço.

## Limitações
- Só funciona em **Android** (o iPhone não permite este tipo de app).
- O Instagram/YouTube mudam a interface de vez em quando. A deteção usa os IDs internos dos ecrãs e, se falharem, o texto "Reels"/"Shorts" na barra inferior. Se deixar de funcionar após uma atualização, os IDs em `BlockerService.kt` têm de ser atualizados.
