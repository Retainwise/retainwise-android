package com.retainwise.sample

import android.app.Activity
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.retainwise.Retainwise

/** Buttons for each SDK call. Plain Views, no AppCompat, so it builds with the SDK alone. */
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        column.setPadding(pad, pad, pad, pad)

        val title = TextView(this)
        title.text = "retainwise sample (SDK ${Retainwise.VERSION})"
        title.textSize = 20f
        column.addView(title)

        val surveyKey = EditText(this)
        surveyKey.hint = "Survey key for show(), e.g. nps"
        column.addView(surveyKey)

        fun button(label: String, action: () -> Unit) {
            val b = Button(this)
            b.text = label
            b.isAllCaps = false
            b.setOnClickListener { action() }
            column.addView(b)
        }

        button("identify(\"user_42\", name, email, plan)") {
            Retainwise.identify("user_42", mapOf("name" to "Ada Lovelace", "email" to "ada@example.com", "plan" to "Scale"))
        }
        button("group(\"acc_7\", Orbitly)") { Retainwise.group("acc_7", mapOf("name" to "Orbitly", "seats" to 12)) }
        button("screen(\"Settings\")") { Retainwise.screen("Settings") }
        button("track(\"export_done\")") { Retainwise.track("export_done", mapOf("format" to "csv")) }
        button("show(key)") { Retainwise.show(surveyKey.text.toString().trim()) }
        button("show(key, force = true)") { Retainwise.show(surveyKey.text.toString().trim(), force = true) }
        button("set(\"de\", \"DE\")") { Retainwise.set("de", "DE") }
        button("close()") { Retainwise.close() }
        button("reset() (log out)") { Retainwise.reset() }

        val scroll = ScrollView(this)
        scroll.addView(column)
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        Retainwise.screen("Home")
    }
}
