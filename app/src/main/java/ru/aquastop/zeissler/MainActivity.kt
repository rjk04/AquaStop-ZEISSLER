
package ru.aquastop.zeissler

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this)
        layout.orientation = LinearLayout.VERTICAL
        layout.gravity = Gravity.CENTER
        layout.setPadding(24, 32, 24, 32)
        layout.setBackgroundColor(Color.rgb(241, 245, 248))

        val title = TextView(this)
        title.text = "АкваСтоп ZEISSLER"
        title.textSize = 26f
        title.setTextColor(Color.rgb(11, 75, 102))
        title.gravity = Gravity.CENTER

        val version = TextView(this)
        version.text = "Версия 4.0"
        version.textSize = 18f
        version.gravity = Gravity.CENTER

        val warning = TextView(this)
        warning.text = "Демонстрационный режим\nКонтроллер пока не подключён."
        warning.textSize = 16f
        warning.gravity = Gravity.CENTER
        warning.setPadding(0, 30, 0, 0)

        layout.addView(title)
        layout.addView(version)
        layout.addView(warning)

        setContentView(layout)
    }
}
