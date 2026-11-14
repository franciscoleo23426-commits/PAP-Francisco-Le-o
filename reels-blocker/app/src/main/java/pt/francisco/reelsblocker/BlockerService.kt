package pt.francisco.reelsblocker

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

/**
 * Serviço de acessibilidade que vigia apenas o Instagram, YouTube, Facebook e TikTok.
 *
 * Regras:
 *  1. Se a ABA de vídeos curtos (Reels / Shorts) estiver selecionada -> volta atrás.
 *  2. Se estiver aberto o leitor de vídeos curtos (por ex. um reel que te mandaram
 *     por mensagem), o vídeo pode ser visto, mas assim que fizeres scroll para o
 *     próximo -> volta atrás (regressas à conversa).
 *  3. TikTok (opcional) é bloqueado por completo, porque a app inteira é scroll infinito.
 *
 * O resto das apps (página inicial, mensagens, perfis, pesquisa...) funciona normalmente.
 */
class BlockerService : AccessibilityService() {

    private data class AppRules(
        val prefKey: String,
        /** IDs de botões da barra inferior que correspondem à aba de vídeos curtos. */
        val tabIds: List<String>,
        /** Texto/descrição do botão da aba (plano B caso os IDs mudem). */
        val tabLabels: List<String>,
        /** IDs de elementos que só existem dentro do leitor de vídeos curtos. */
        val viewerIds: List<String>,
    )

    private val rules = mapOf(
        "com.instagram.android" to AppRules(
            prefKey = Prefs.INSTAGRAM,
            tabIds = listOf("com.instagram.android:id/clips_tab"),
            tabLabels = listOf("Reels"),
            viewerIds = listOf(
                "com.instagram.android:id/clips_viewer_view_pager",
                "com.instagram.android:id/clips_viewer_fragment_container",
            ),
        ),
        "com.google.android.youtube" to AppRules(
            prefKey = Prefs.YOUTUBE,
            tabIds = emptyList(),
            tabLabels = listOf("Shorts"),
            viewerIds = listOf(
                "com.google.android.youtube:id/reel_recycler",
                "com.google.android.youtube:id/reel_player_page_container",
                "com.google.android.youtube:id/reel_watch_player",
            ),
        ),
        "com.facebook.katana" to AppRules(
            prefKey = Prefs.FACEBOOK,
            tabIds = emptyList(),
            tabLabels = listOf("Reels"),
            viewerIds = emptyList(),
        ),
    )

    private val tiktokPackages = setOf(
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill",
        "com.ss.android.ugc.aweme",
    )

    /** Momento em que o leitor de vídeos curtos foi detetado (0 = fechado). */
    private var viewerOpenedAt = 0L
    private var viewerPackage: String? = null
    private var lastActionAt = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        Toast.makeText(this, "Bloqueador de Reels ativo", Toast.LENGTH_SHORT).show()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return

        if (pkg in tiktokPackages) {
            if (Prefs.isOn(this, Prefs.TIKTOK)) {
                block(GLOBAL_ACTION_HOME, "TikTok bloqueado")
            }
            return
        }

        val app = rules[pkg] ?: return
        if (!Prefs.isOn(this, app.prefKey)) return
        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != pkg) return

        // Regra 1: a aba Reels/Shorts está selecionada.
        if (isShortsTabSelected(root, app)) {
            block(GLOBAL_ACTION_BACK, "Aba de vídeos curtos bloqueada")
            return
        }

        // Regra 2: leitor aberto (ex.: vindo das mensagens) -> só 1 vídeo, sem scroll.
        val viewerOpen = app.viewerIds.any { hasId(root, it) }
        val now = SystemClock.uptimeMillis()
        if (!viewerOpen) {
            if (viewerPackage == pkg) {
                viewerOpenedAt = 0L
                viewerPackage = null
            }
            return
        }
        if (viewerPackage != pkg || viewerOpenedAt == 0L) {
            viewerOpenedAt = now
            viewerPackage = pkg
            return
        }

        // Ignora eventos de scroll da animação de abertura do vídeo.
        val grace = now - viewerOpenedAt > OPEN_GRACE_MS
        if (grace && event.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED) {
            viewerOpenedAt = 0L
            viewerPackage = null
            block(GLOBAL_ACTION_BACK, "Scroll de reels bloqueado")
        }
    }

    private fun isShortsTabSelected(root: AccessibilityNodeInfo, app: AppRules): Boolean {
        for (id in app.tabIds) {
            val nodes = root.findAccessibilityNodeInfosByViewId(id)
            if (nodes.any { it.isSelected }) return true
            if (nodes.isNotEmpty()) return false // botão encontrado mas não selecionado
        }
        // Plano B: procurar um botão da barra inferior com o nome "Reels"/"Shorts".
        for (label in app.tabLabels) {
            for (node in root.findAccessibilityNodeInfosByText(label)) {
                if (!isExactLabel(node, label)) continue
                if (node.isSelected || node.parent?.isSelected == true) {
                    if (isInBottomBar(node)) return true
                }
            }
        }
        return false
    }

    private fun isExactLabel(node: AccessibilityNodeInfo, label: String): Boolean {
        val text = node.text?.toString()?.trim()
        val desc = node.contentDescription?.toString()?.trim()
        return text.equals(label, ignoreCase = true) ||
            desc.equals(label, ignoreCase = true) ||
            desc?.startsWith("$label,", ignoreCase = true) == true ||
            desc?.startsWith("$label ", ignoreCase = true) == true
    }

    /** O botão tem de estar no quinto inferior do ecrã (barra de navegação da app). */
    private fun isInBottomBar(node: AccessibilityNodeInfo): Boolean {
        val bounds = android.graphics.Rect()
        node.getBoundsInScreen(bounds)
        val screenH = resources.displayMetrics.heightPixels
        return bounds.top > screenH * 0.8
    }

    private fun hasId(root: AccessibilityNodeInfo, id: String) =
        root.findAccessibilityNodeInfosByViewId(id).isNotEmpty()

    private fun block(action: Int, message: String) {
        val now = SystemClock.uptimeMillis()
        if (now - lastActionAt < ACTION_COOLDOWN_MS) return
        lastActionAt = now
        performGlobalAction(action)
        Prefs.incrementBlocked(this)
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    override fun onInterrupt() {}

    companion object {
        private const val OPEN_GRACE_MS = 1200L
        private const val ACTION_COOLDOWN_MS = 800L
    }
}
