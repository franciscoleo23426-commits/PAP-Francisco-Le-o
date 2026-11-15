package pt.francisco.reelsblocker

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

/**
 * Serviço de acessibilidade que vigia apenas o Instagram, YouTube, Facebook e TikTok.
 *
 * Regra única: só atua quando passas de um vídeo curto em ecrã inteiro para o seguinte
 * (scroll num "leitor" de reels/shorts/tiktoks). Nessa altura volta atrás.
 *
 *  - Abrir a app, a página inicial, os reels que aparecem na página inicial, as mensagens,
 *    os perfis, etc. -> nada acontece.
 *  - Abrir um reel/vídeo que te mandaram -> podes vê-lo; se deslizares para o próximo, voltas
 *    para a conversa.
 *  - No TikTok, deslizar no feed leva-te para a Caixa de entrada (mensagens).
 */
class BlockerService : AccessibilityService() {

    private data class AppRules(
        val prefKey: String,
        /** Se não vazio, o leitor tem de ter um destes pedaços no ID (dentro do próprio leitor). */
        val idHints: List<String>,
        /** IDs exatos que, se visíveis, confirmam que o leitor de reels está aberto. */
        val viewerIds: List<String>,
        /** Nome do botão para onde ir em vez de "voltar" (ex.: Caixa de entrada no TikTok). */
        val redirectLabels: List<String> = emptyList(),
    )

    private val tiktok = AppRules(
        prefKey = Prefs.TIKTOK,
        idHints = emptyList(),
        viewerIds = emptyList(),
        redirectLabels = listOf("Caixa de entrada", "Inbox", "Mensagens", "Messages"),
    )

    private val rules = mapOf(
        "com.instagram.android" to AppRules(
            prefKey = Prefs.INSTAGRAM,
            idHints = listOf("clips"),
            viewerIds = listOf(
                "com.instagram.android:id/clips_viewer_view_pager",
                "com.instagram.android:id/clips_viewer_fragment_container",
            ),
        ),
        "com.google.android.youtube" to AppRules(
            prefKey = Prefs.YOUTUBE,
            idHints = listOf("reel"),
            viewerIds = listOf(
                "com.google.android.youtube:id/reel_recycler",
                "com.google.android.youtube:id/reel_player_page_container",
            ),
        ),
        "com.facebook.katana" to AppRules(
            prefKey = Prefs.FACEBOOK,
            idHints = emptyList(),
            viewerIds = emptyList(),
        ),
        "com.zhiliaoapp.musically" to tiktok,
        "com.ss.android.ugc.trill" to tiktok,
        "com.ss.android.ugc.aweme" to tiktok,
    )

    /** Leitor que estamos a seguir e o índice do vídeo em que ele estava quando o vimos. */
    private var pagerKey: Int? = null
    private var pagerBaseIndex = -1
    private var pagerScrollY = 0

    private var lastActionAt = 0L
    private val recentActions = ArrayDeque<Long>()
    private var pausedUntil = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        Toast.makeText(this, "Bloqueador de Reels ativo", Toast.LENGTH_SHORT).show()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        val app = rules[pkg] ?: return

        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            resetPager()
            return
        }
        if (event.eventType != AccessibilityEvent.TYPE_VIEW_SCROLLED) return
        if (!Prefs.isOn(this, app.prefKey)) return

        val source = event.source ?: return
        if (!isFullScreenPager(source)) return
        if (!matchesApp(source, app)) return

        // Um leitor novo: guarda o vídeo atual. O vídeo que abriste pode ser visto à vontade.
        val key = source.hashCode()
        if (key != pagerKey) {
            pagerKey = key
            pagerBaseIndex = event.fromIndex
            pagerScrollY = 0
            return
        }

        if (movedToAnotherVideo(event)) {
            resetPager()
            block(app)
        }
    }

    /** Verdadeiro quando o utilizador mudou de vídeo (e não apenas tocou/arrastou um bocadinho). */
    private fun movedToAnotherVideo(event: AccessibilityEvent): Boolean {
        if (event.fromIndex >= 0 && pagerBaseIndex >= 0) {
            return event.fromIndex != pagerBaseIndex
        }
        // Plano B para apps que não dizem o índice: soma do deslocamento vertical.
        if (android.os.Build.VERSION.SDK_INT < 28) return false
        pagerScrollY += event.scrollDeltaY
        return kotlin.math.abs(pagerScrollY) > screenHeight() * 0.5
    }

    /**
     * Um "leitor de vídeos curtos" é uma lista que ocupa (quase) o ecrã todo e em que
     * um único item preenche o ecrã. A página inicial, as conversas, etc. têm vários itens
     * visíveis ao mesmo tempo, por isso não contam.
     */
    private fun isFullScreenPager(node: AccessibilityNodeInfo): Boolean {
        val screenH = screenHeight()
        val screenW = resources.displayMetrics.widthPixels
        val b = Rect()
        node.getBoundsInScreen(b)
        if (b.height() < screenH * 0.65 || b.width() < screenW * 0.9) return false

        var bigChildren = 0
        var visibleChildren = 0
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (!child.isVisibleToUser) continue
            visibleChildren++
            val cb = Rect()
            child.getBoundsInScreen(cb)
            if (cb.height() >= b.height() * 0.9) bigChildren++
        }
        return bigChildren >= 1 && visibleChildren <= 3
    }

    private fun matchesApp(source: AccessibilityNodeInfo, app: AppRules): Boolean {
        if (app.idHints.isEmpty() && app.viewerIds.isEmpty()) return true

        var node: AccessibilityNodeInfo? = source
        var depth = 0
        while (node != null && depth < 6) {
            val id = node.viewIdResourceName
            if (id != null && app.idHints.any { id.contains(it, ignoreCase = true) }) return true
            node = node.parent
            depth++
        }
        val root = rootInActiveWindow ?: return false
        return app.viewerIds.any { id ->
            root.findAccessibilityNodeInfosByViewId(id).any { it.isVisibleToUser }
        }
    }

    private fun block(app: AppRules) {
        val now = SystemClock.uptimeMillis()
        if (now < pausedUntil) return
        if (now - lastActionAt < ACTION_COOLDOWN_MS) return

        // Segurança: se atuarmos demasiadas vezes seguidas, algo está mal detetado -> pausa,
        // para nunca deixar a app inutilizável.
        while (recentActions.isNotEmpty() && now - recentActions.first() > 10_000) {
            recentActions.removeFirst()
        }
        if (recentActions.size >= 4) {
            pausedUntil = now + 30_000
            recentActions.clear()
            Toast.makeText(this, "Bloqueador em pausa 30 s", Toast.LENGTH_SHORT).show()
            return
        }
        recentActions.addLast(now)
        lastActionAt = now

        if (!clickRedirect(app)) performGlobalAction(GLOBAL_ACTION_BACK)
        Prefs.incrementBlocked(this)
        Toast.makeText(this, "Scroll de vídeos curtos bloqueado", Toast.LENGTH_SHORT).show()
    }

    /** No TikTok, em vez de voltar atrás (o que fecharia a app), abre a Caixa de entrada. */
    private fun clickRedirect(app: AppRules): Boolean {
        if (app.redirectLabels.isEmpty()) return false
        val root = rootInActiveWindow ?: return false
        for (label in app.redirectLabels) {
            for (node in root.findAccessibilityNodeInfosByText(label)) {
                val b = Rect()
                node.getBoundsInScreen(b)
                if (b.top < screenHeight() * 0.8) continue // só a barra inferior
                var target: AccessibilityNodeInfo? = node
                while (target != null && !target.isClickable) target = target.parent
                if (target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return true
            }
        }
        return false
    }

    private fun resetPager() {
        pagerKey = null
        pagerBaseIndex = -1
        pagerScrollY = 0
    }

    private fun screenHeight() = resources.displayMetrics.heightPixels

    override fun onInterrupt() {}

    companion object {
        private const val ACTION_COOLDOWN_MS = 1000L
    }
}
