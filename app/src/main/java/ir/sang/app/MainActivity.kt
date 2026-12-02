package ir.sang.app

import android.app.Activity
import android.os.Bundle
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    private val navy = 0xFF183247.toInt()
    private val ink = 0xFF243746.toInt()
    private val muted = 0xFF647887.toInt()
    private val canvas = 0xFFF3F6F8.toInt()
    private val accent = 0xFF16836D.toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = navy
        window.navigationBarColor = navy
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
        renderHome()
    }

    private fun renderHome() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(canvas)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(18), dp(20), dp(18), dp(18))
        }
        val scroll = ScrollView(this).apply { addView(page) }

        page.addView(label("SANG  |  مدیریت تولید سنگ اسلب", 22, navy, true))
        page.addView(label("مدیریت یکپارچه از خرید کوپ تا تولید و فروش", 13, muted, false).withTop(6))
        page.addView(space(22))

        val summary = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            setBackgroundColor(0xFFFFFFFF.toInt())
        }
        summary.addView(label("نمای کلی کارگاه", 17, ink, true))
        summary.addView(label("هنوز کوپی ثبت نشده است. برای شروع، پرونده اولین کوپ را ایجاد کنید.", 14, muted, false).withTop(10))
        page.addView(summary)

        page.addView(label("عملیات اصلی", 17, ink, true).withTop(24))
        addAction(page, "＋  ثبت کوپ جدید", "ثبت اطلاعات معدن، فروشنده، ابعاد، وزن، قیمت خرید و حمل")
        addAction(page, "▤  پرونده‌های کوپ", "مشاهده سوابق خرید، مراحل فرآوری، هزینه‌ها و تولید هر کوپ")
        addAction(page, "⚙  مراحل و هزینه‌ها", "تعریف مراحل فرآوری، تعرفه‌ها، مواد مصرفی و هزینه‌های عمومی")
        addAction(page, "▦  تولید و انبار اسلب", "ثبت ابعاد تک‌تک اسلب‌ها، متراژ، ضخامت و درجه کیفیت")
        addAction(page, "⇧  فروش و گزارش‌ها", "ثبت فروش و مشاهده بهای تمام‌شده، راندمان و سود")

        page.addView(label("نسخه ۱.۰.۰ — اسکلت اولیه", 11, muted, false).withTop(26))
        setContentView(scroll)
    }

    private fun addAction(parent: LinearLayout, title: String, description: String) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(14), dp(15), dp(14))
            setBackgroundColor(0xFFFFFFFF.toInt())
        }
        card.addView(label(title, 16, navy, true))
        card.addView(label(description, 12, muted, false).withTop(6))
        parent.addView(card.withTop(10))
    }

    private fun label(value: String, size: Int, color: Int, bold: Boolean) =
        TextView(this).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(color)
            gravity = Gravity.RIGHT
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            textDirection = View.TEXT_DIRECTION_RTL
        }

    private fun space(height: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(height))
    }

    private fun View.withTop(top: Int): View {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(top) }
        return this
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
