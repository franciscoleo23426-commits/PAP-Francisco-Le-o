package pt.francisco.reelsblocker

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var counter: TextView
    private lateinit var openSettings: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (16 * resources.displayMetrics.density).toInt()

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        status = TextView(this).apply {
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, pad, 0, pad)
        }
        layout.addView(status)

        openSettings = Button(this).apply {
            text = "Abrir definições de acessibilidade"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
        layout.addView(openSettings)

        layout.addView(Button(this).apply {
            text = "Abrir informações da app (permitir definições restritas)"
            setOnClickListener {
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        .setData(android.net.Uri.parse("package:$packageName"))
                )
            }
        })

        layout.addView(TextView(this).apply {
            text = "\nO que bloquear:"
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
        })

        addSwitch(layout, Prefs.INSTAGRAM,
            "Instagram – scroll de reels\n(página inicial, reels do feed e reels das mensagens funcionam)")
        addSwitch(layout, Prefs.YOUTUBE,
            "YouTube – scroll de Shorts\n(vídeos normais e Shorts enviados por link abrem)")
        addSwitch(layout, Prefs.FACEBOOK, "Facebook – scroll de Reels")
        addSwitch(layout, Prefs.TIKTOK, "TikTok – scroll do feed\n(mensagens e vídeos enviados funcionam; ao deslizar no feed vai para a Caixa de entrada)")

        counter = TextView(this).apply { setPadding(0, pad, 0, 0) }
        layout.addView(counter)

        layout.addView(TextView(this).apply {
            setPadding(0, pad, 0, 0)
            setTextColor(Color.GRAY)
            text = "Como ativar:\n" +
                "1. Carrega no botão acima.\n" +
                "2. Escolhe \"Apps instaladas\" (ou \"Serviços transferidos\") → \"Bloqueador de Reels\" → Ativar.\n" +
                "3. Se aparecer \"Definição restrita\": carrega em OK, depois no 2.º botão acima → ⋮ (canto superior direito) → \"Permitir definições restritas\" e repete o passo 2.\n" +
                "   (A opção ⋮ só aparece DEPOIS de tentares ativar uma vez.)\n\n" +
                "Esta app não usa internet e não recolhe dados."
        })

        setContentView(ScrollView(this).apply { addView(layout) })
    }

    private fun addSwitch(parent: LinearLayout, key: String, label: String) {
        parent.addView(Switch(this).apply {
            text = label
            isChecked = Prefs.isOn(this@MainActivity, key)
            setPadding(0, 12, 0, 12)
            setOnCheckedChangeListener { _, checked -> Prefs.set(this@MainActivity, key, checked) }
        })
    }

    override fun onResume() {
        super.onResume()
        val on = isServiceEnabled()
        status.text = if (on) "✅ Bloqueio ATIVO" else "❌ Bloqueio DESATIVADO"
        status.setTextColor(if (on) Color.rgb(46, 125, 50) else Color.rgb(198, 40, 40))
        openSettings.text = if (on) "Definições de acessibilidade" else "Ativar bloqueio"
        counter.text = "Vezes que o bloqueio atuou: ${Prefs.blockedCount(this)}"
    }

    private fun isServiceEnabled(): Boolean {
        val enabled = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val me = ComponentName(this, BlockerService::class.java)
        return enabled.split(':').any {
            ComponentName.unflattenFromString(it) == me
        }
    }
}
