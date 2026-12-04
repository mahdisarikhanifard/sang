package ir.sang.app

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.os.Build
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import android.graphics.Typeface
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import android.text.Editable
import android.text.TextWatcher
import android.content.ContentValues
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var db: SangDatabase
    private val navy = Color.rgb(21,43,62)
    private val teal = Color.rgb(17,132,111)
    private val bg = Color.rgb(242,246,248)
    private val ink = Color.rgb(35,52,66)
    private val muted = Color.rgb(105,123,137)
    private val white = Color.WHITE
    private val containers = HashMap<Int,LinearLayout>()
    private var validationFailed=false
    private val screenHistory = java.util.ArrayDeque<View>()
    private var clearHistoryOnNextNavigation = false
    private val systemBackCallback = OnBackInvokedCallback { handleBackPress() }

    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        db=SangDatabase(this)
        window.statusBarColor=navy
        window.navigationBarColor=navy
        window.decorView.layoutDirection=View.LAYOUT_DIRECTION_RTL
        if(Build.VERSION.SDK_INT>=33) window.onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT,systemBackCallback)
        dashboard()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        handleBackPress()
    }
    private fun handleBackPress() {
        if(screenHistory.isNotEmpty()) {
            goBack()
        } else {
            AlertDialog.Builder(this)
                .setTitle("خروج از برنامه")
                .setMessage("آیا می‌خواهید از برنامه خارج شوید؟")
                .setPositiveButton("خروج") { _, _ -> finish() }
                .setNegativeButton("ادامه کار", null)
                .show()
        }
    }
    private fun goBack() {
        if(screenHistory.isEmpty()) return
        val previous=screenHistory.removeLast()
        setContentView(previous)
    }

    private fun dashboard() {
        val p=page()
        p.addView(header("SANG","مدیریت هوشمند تولید سنگ اسلب"))
        p.addView(section("نمای کلی کارخانه","خلاصه وضعیت خرید، تولید و موجودی"))
        val blocks=db.scalar("SELECT COUNT(*) FROM blocks")
        val active=db.scalar("SELECT COUNT(*) FROM blocks WHERE status NOT IN ('تکمیل‌شده','بسته‌شده')")
        val area=db.decimalScalar("SELECT COALESCE(SUM(area*availableQuantity),0) FROM slabs WHERE status='موجود'")
        val costs=db.scalar("SELECT COALESCE(SUM(purchaseCost+transportCost),0) FROM blocks")+db.scalar("SELECT COALESCE(SUM(amount),0) FROM expenses")
        p.addView(statRow(stat("تعداد کوپ‌ها",blocks.toString(),"پرونده ثبت‌شده"),stat("در حال فرآوری",active.toString(),"پرونده فعال")))
        p.addView(statRow(stat("موجودی اسلب",fmt(area)+" م²","قابل فروش"),stat("هزینه ثبت‌شده",money(costs),"ریال")))
        p.addView(section("عملیات اصلی","تمام بخش‌ها به پرونده‌های واقعی متصل هستند"))
        action(p,"＋  ثبت کوپ جدید","ثبت معدن، فروشنده، وزن، ابعاد، خرید و حمل"){blockForm()}
        action(p,"▤  پرونده‌های کوپ","سوابق خرید، هزینه‌ها، مراحل و تولید هر کوپ"){blocksPage()}
        action(p,"⚙  تعریف عنوان هزینه‌ها","مدیریت فهرست هزینه‌های قابل انتخاب در ثبت هزینه"){stagesPage()}
        action(p,"▦  تولید و انبار اسلب","ثبت اسلب، متراژ، ضخامت و کیفیت"){inventoryPage()}
        action(p,"▣  فروش اسلب‌ها","ثبت اسلب، فروش جدید و جست‌وجوی سوابق فروش"){salesPage()}
        action(p,"▥  هزینه‌های عمومی کارخانه","ثبت هزینه مشترک و روش تخصیص"){expenseForm(null,true)}
        action(p,"▧  گزارش‌های مدیریتی","بهای تمام‌شده، راندمان، ضایعات و فروش"){reportsPage()}
        action(p,"☷  پشتیبان‌گیری و بازیابی","خروجی گرفتن از اطلاعات یا بازیابی فایل پشتیبان"){backupMenu()}
        p.addView(note("نسخه اولیه آفلاین است؛ اطلاعات روی همین دستگاه ذخیره می‌شود. پشتیبان‌گیری منظم ضروری است."))
        setContentView(navigation(p,"خانه"))
    }

    private fun blocksPage() {
        val p=page(); p.addView(header("پرونده‌های کوپ","جست‌وجو بر اساس شماره، وضعیت فرآوری، نوع سنگ و مشخصات خرید"))
        p.addView(primary("＋ ایجاد پرونده کوپ"){blockForm()})
        val f=fields(listOf("شماره / کد کوپ","نوع سنگ","وضعیت فرآوری","نام معدن","فروشنده"))
        f[2].hint="وضعیت: خریداری‌شده، در حال فرآوری، تکمیل‌شده..."
        val filterBox=f[0].parent as? ViewGroup
        if(filterBox!=null)p.addView(filterBox)
        val results=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
        fun runSearch(){
            results.removeAllViews()
            val args=arrayOf("%"+f[0].text.toString().trim()+"%","%"+f[1].text.toString().trim()+"%","%"+f[2].text.toString().trim()+"%","%"+f[3].text.toString().trim()+"%","%"+f[4].text.toString().trim()+"%")
            var found=0
            db.rows("""SELECT id,code,stoneType,status,quarry,supplier,weight FROM blocks
                WHERE code LIKE ? AND COALESCE(stoneType,'') LIKE ? AND COALESCE(status,'') LIKE ?
                AND COALESCE(quarry,'') LIKE ? AND COALESCE(supplier,'') LIKE ? ORDER BY id DESC""",args){
                found++
                val id=it.getLong(0);val code=it.getString(1)?: "";val type=it.getString(2)?: "سنگ";val status=it.getString(3)?: ""
                action(results,"کوپ "+code,type+" • "+status+" • معدن: "+(it.getString(4)?: "—")+" • فروشنده: "+(it.getString(5)?: "—")+" • وزن: "+fmt(it.getDouble(6))+" تن"){blockDetail(id)}
            }
            if(found==0)results.addView(empty("کوپی پیدا نشد","عبارت جست‌وجو یا فیلتر وضعیت و نوع سنگ را تغییر دهید."))
        }
        p.addView(primary("جست‌وجو / اعمال فیلتر"){runSearch()})
        p.addView(primary("پاک کردن فیلترها"){f.forEach{it.setText("")};runSearch()})
        p.addView(results);runSearch()
        setContentView(navigation(p,"کوپ‌ها"))
    }

    private fun blockDetail(id:Long) {
        var code=""; var type=""; var quarry=""; var supplier=""; var status=""; var weight=0.0; var purchase=0L; var transport=0L
        db.rows("SELECT code,stoneType,quarry,supplier,status,weight,purchaseCost,transportCost FROM blocks WHERE id=?",arrayOf(id.toString())) {
            code=it.getString(0)?: ""; type=it.getString(1)?: ""; quarry=it.getString(2)?: ""; supplier=it.getString(3)?: ""
            status=it.getString(4)?: ""; weight=it.getDouble(5); purchase=it.getLong(6); transport=it.getLong(7)
        }
        val expenses=db.scalar("SELECT COALESCE(SUM(amount),0) FROM expenses WHERE blockId=? AND isOverhead=0",arrayOf(id.toString()))
        val overhead=allocatedOverhead(id)
        val area=db.decimalScalar("SELECT COALESCE(SUM(area*quantity),0) FROM slabs WHERE blockId=? AND grade NOT LIKE '%ضایعات%'",arrayOf(id.toString()))
        val n=db.scalar("SELECT COALESCE(SUM(quantity),0) FROM slabs WHERE blockId=?",arrayOf(id.toString()))
        val totalCost=purchase+transport+expenses+overhead
        val p=page(); p.addView(header("پرونده کوپ "+code,type+" • "+status))
        p.addView(info("مشخصات خرید",listOf("معدن" to quarry,"فروشنده" to supplier,"وزن" to fmt(weight)+" تن","خرید" to money(purchase)+" ریال","حمل" to money(transport)+" ریال","هزینه مستقیم" to money(expenses)+" ریال","سهم هزینه عمومی" to money(overhead)+" ریال")))
        p.addView(statRow(stat("کل هزینه",money(totalCost),"ریال"),stat("تولید",fmt(area)+" م²",n.toString()+" اسلب")))
        p.addView(info("بهای تمام‌شده کوپ",listOf("کل هزینه تخصیص‌یافته" to money(totalCost)+" ریال","هزینه هر مترمربع" to if(area>0) money((totalCost/area).toLong())+" ریال" else "پس از ثبت تولید")))
        p.addView(section("عملیات پرونده","هر ثبت به همین کوپ متصل می‌شود"))
        action(p,"＋ ثبت هزینه / مرحله فرآوری","برش، رزین، توری، ساب، پولیش و غیره"){expenseForm(id,false)}
        action(p,"▦ ثبت اسلب تولیدشده","ابعاد، تعداد، ضخامت، کیفیت و متراژ خودکار"){slabForm(id)}
        action(p,"▤ ریز هزینه‌های کوپ","مشاهده هزینه‌های مستقیم"){expensesPage(id)}
        action(p,"▧ اسلب‌های این کوپ","مشاهده خروجی تولید"){slabsPage(id)}
        action(p,"✎ تغییر وضعیت پرونده","خریداری‌شده، در حال فرآوری، تکمیل‌شده یا بسته‌شده"){statusDialog(id,status)}
        setContentView(navigation(p,"کوپ‌ها"))
    }

    private fun expensesPage(id:Long) {
        val p=page(); p.addView(header("هزینه‌های کوپ","ریز هزینه‌های ثبت‌شده"))
        db.rows("SELECT title,amount,category,expenseDate,quantity,unit FROM expenses WHERE blockId=? ORDER BY id DESC",arrayOf(id.toString())) {
            val amount=it.getLong(1);val quantity=it.getDouble(4);val unit=it.getString(5)?: "کل کوپ"
            val rate=if(unit=="کل کوپ"||quantity<=0) "—" else money((amount/quantity).toLong())+" ریال / "+unit
            p.addView(info(it.getString(0)?: "هزینه",listOf("هزینه نهایی" to money(amount)+" ریال","مبنای محاسبه" to unit,"مقدار مبنا" to fmt(quantity),"نرخ واحد" to rate,"گروه" to (it.getString(2)?: "—"),"تاریخ" to (it.getString(3)?: "—"))))
        }
        p.addView(primary("＋ ثبت هزینه"){expenseForm(id,false)})
        setContentView(navigation(p,"کوپ‌ها"))
    }

    private fun stagesPage() {
        val p=page(); p.addView(header("عنوان هزینه‌ها","تعریف و مدیریت فهرست هزینه‌های قابل انتخاب در فرم ثبت هزینه"))
        p.addView(primary("＋ افزودن عنوان هزینه"){stageForm()})
        db.rows("SELECT id,name,unit,defaultRate,active FROM stages ORDER BY sortOrder,id") {
            val id=it.getLong(0); val name=it.getString(1)?: ""; val unit=it.getString(2)?: ""; val rate=it.getLong(3); val active=it.getInt(4)==1
            action(p,name,"واحد: "+unit+" • نرخ پایه: "+money(rate)+" ریال • "+if(active) "فعال" else "غیرفعال"){
                AlertDialog.Builder(this).setTitle(name).setItems(arrayOf("ویرایش نام و تعرفه","فعال / غیرفعال")) { _,which ->
                    if(which==0) {
                        val f=fields(listOf("نام مرحله","واحد محاسبه","نرخ پایه ریال"))
                        f[0].setText(name); f[1].setText(unit); f[2].setText(rate.toString())
                        formDialog("ویرایش مرحله",f) {
                            val v=ContentValues().apply { put("name",f[0].text.toString()); put("unit",f[1].text.toString()); put("defaultRate",longNum(f[2].text.toString())) }
                            db.update("stages",v,"id=?",arrayOf(id.toString())); stagesPage()
                        }
                    } else {
                        db.update("stages",ContentValues().apply{put("active",if(active) 0 else 1)},"id=?",arrayOf(id.toString())); stagesPage()
                    }
                }.setNegativeButton("بستن",null).show()
            }
        }
        p.addView(note("این فهرست، عنوان‌های قابل انتخاب در فرم ثبت هزینه است. برای هر عنوان می‌توانید نرخ پیشنهادی تعریف کنید؛ روش محاسبه نهایی را هنگام ثبت هزینه همان کوپ انتخاب می‌کنید."))
        setContentView(navigation(p,"مراحل"))
    }

    private fun inventoryPage() {
        val p=page();p.addView(header("انبار اسلب","جست‌وجو بر اساس نام، کوپ، کیفیت و ابعاد"))
        val area=db.decimalScalar("SELECT COALESCE(SUM(area*availableQuantity),0) FROM slabs WHERE status='موجود'")
        val count=db.scalar("SELECT COALESCE(SUM(availableQuantity),0) FROM slabs WHERE status='موجود'")
        p.addView(statRow(stat("متراژ موجود",fmt(area)+" م²","قابل فروش"),stat("تعداد موجود",count.toString(),"عدد اسلب")))
        val f=fields(listOf("نام یا کد اسلب / کد کوپ","کیفیت","طول (متر)","عرض (متر)","ضخامت (متر)"))
        val filterBox=f[0].parent as? ViewGroup
        if(filterBox!=null)p.addView(filterBox)
        val results=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
        fun runSearch(){
            results.removeAllViews()
            val q="%"+f[0].text.toString().trim()+"%";val g="%"+f[1].text.toString().trim()+"%"
            val l="%"+f[2].text.toString().trim()+"%";val w="%"+f[3].text.toString().trim()+"%";val t="%"+f[4].text.toString().trim()+"%"
            var found=0
            db.rows("""SELECT s.id,s.slabCode,s.area,s.availableQuantity,s.grade,s.thicknessMm,b.code,s.lengthCm,s.widthCm
                FROM slabs s JOIN blocks b ON b.id=s.blockId
                WHERE s.status='موجود' AND (s.slabCode LIKE ? OR b.code LIKE ? OR s.grade LIKE ?)
                AND s.grade LIKE ? AND CAST(s.lengthCm AS TEXT) LIKE ? AND CAST(s.widthCm AS TEXT) LIKE ?
                AND CAST(s.thicknessMm AS TEXT) LIKE ? ORDER BY s.id DESC""",arrayOf(q,q,q,g,l,w,t)){
                found++;val id=it.getLong(0);val code=it.getString(1)?: "اسلب";val unit=it.getDouble(2);val qty=it.getInt(3)
                action(results,code+" • "+qty+" عدد • "+fmt(unit*qty)+" مترمربع",
                    "کوپ "+(it.getString(6)?: "")+" • "+fmt(it.getDouble(7))+"×"+fmt(it.getDouble(8))+" متر • ضخامت "+fmt(it.getDouble(5))+" متر • "+(it.getString(4)?: "")){slabMenu(id,code,unit,qty)}
            }
            if(found==0)results.addView(empty("موردی پیدا نشد","فیلترها را تغییر دهید."))
        }
        p.addView(primary("جست‌وجو / اعمال فیلتر"){runSearch()})
        p.addView(primary("پاک کردن فیلترها"){f.forEach{it.setText("")};runSearch()})
        p.addView(results);runSearch()
        p.addView(note("هر ردیف نماینده یک گروه اسلب هم‌اندازه است و تعداد و متراژ کل آن نمایش داده می‌شود."))
        setContentView(navigation(p,"انبار"))
    }
    private fun salesPage() {
        val p=page()
        p.addView(header("فروش اسلب","ثبت فروش و جست‌وجوی سوابق فروش"))
        val totalSales=db.scalar("SELECT COUNT(*) FROM sales")
        val soldArea=db.decimalScalar("SELECT COALESCE(SUM(area),0) FROM sales")
        val revenue=db.scalar("SELECT COALESCE(SUM(total),0) FROM sales")
        val soldCount=db.scalar("SELECT COALESCE(SUM(quantity),0) FROM sales")
        p.addView(statRow(stat("تعداد فاکتور",totalSales.toString(),"ثبت فروش"),stat("متراژ فروخته‌شده",fmt(soldArea)+" م²","مترمربع")))
        p.addView(statRow(stat("تعداد اسلب فروخته‌شده",soldCount.toString(),"ثبت‌های جدید"),stat("مبلغ کل فروش",money(revenue),"ریال")))
        p.addView(primary("＋ ثبت فروش جدید"){chooseSlabForSale()})
        p.addView(section("جست‌وجو و گزارش فروش","فیلتر بر اساس کد اسلب، کد کوپ، مشتری و تاریخ"))
        val f=fields(listOf("کد اسلب","کد کوپ","نام مشتری","تاریخ فروش (۱۴۰۵/۰۹/۱۲)"))
        val filterBox=f[0].parent as? ViewGroup
        if(filterBox!=null)p.addView(filterBox)
        val results=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
        fun runSearch(){
            results.removeAllViews()
            val args=arrayOf("%"+f[0].text.toString().trim()+"%","%"+f[1].text.toString().trim()+"%","%"+f[2].text.toString().trim()+"%","%"+f[3].text.toString().trim()+"%")
            var found=0
            db.rows("""SELECT s.id,s.saleDate,s.area,s.unitPrice,s.total,s.customer,s.notes,s.quantity,
                COALESCE(sl.slabCode,'ثبت قدیمی'),COALESCE(b.code,'')
                FROM sales s LEFT JOIN slabs sl ON sl.id=s.slabId LEFT JOIN blocks b ON b.id=s.blockId
                WHERE COALESCE(sl.slabCode,'') LIKE ? AND COALESCE(b.code,'') LIKE ?
                AND COALESCE(s.customer,'') LIKE ? AND COALESCE(s.saleDate,'') LIKE ?
                ORDER BY s.id DESC""",args){
                found++
                val date=it.getString(1)?: "—";val area=it.getDouble(2)
                val price=it.getLong(3);val total=it.getLong(4);val customer=it.getString(5)?: "—"
                val notes=it.getString(6)?: "";val qty=it.getInt(7)
                val slab=it.getString(8)?: "اسلب";val block=it.getString(9)?: ""
                action(results,"فروش "+slab,
                    money(total)+" ریال • "+fmt(area)+" مترمربع • "+qty+" اسلب • کوپ "+block+" • مشتری: "+customer+" • تاریخ: "+date+" • نرخ هر متر: "+money(price)+" ریال"){
                    AlertDialog.Builder(this).setTitle("جزئیات فروش "+slab)
                        .setMessage("کد کوپ: "+block+"\nتعداد اسلب: "+qty+"\nمتراژ فروش: "+fmt(area)+" مترمربع\nقیمت هر مترمربع: "+money(price)+" ریال\nمبلغ کل: "+money(total)+" ریال\nمشتری: "+customer+"\nتاریخ: "+date+"\nتوضیحات: "+notes)
                        .setPositiveButton("بستن",null).show()
                }
            }
            if(found==0)results.addView(empty("فروشی پیدا نشد","فیلترها را تغییر دهید یا فروش جدید ثبت کنید."))
        }
        p.addView(primary("جست‌وجو / اعمال فیلتر"){runSearch()})
        p.addView(primary("پاک کردن فیلترها"){f.forEach{it.setText("")};runSearch()})
        p.addView(results)
        runSearch()
        setContentView(navigation(p,"فروش"))
    }

    private fun chooseSlabForSale() {
        val ids=mutableListOf<Long>();val labels=mutableListOf<String>()
        db.rows("""SELECT s.id,s.slabCode,s.availableQuantity,s.area,b.code
            FROM slabs s JOIN blocks b ON b.id=s.blockId
            WHERE s.status='موجود' AND s.availableQuantity>0 ORDER BY s.id DESC"""){
            ids.add(it.getLong(0))
            labels.add((it.getString(1)?: "اسلب")+" • کوپ "+(it.getString(4)?: "")+
                " • موجود: "+it.getInt(2)+" عدد • "+fmt(it.getDouble(3)*it.getInt(2))+" مترمربع")
        }
        if(ids.isEmpty()){
            AlertDialog.Builder(this).setTitle("موجودی قابل فروش نیست")
                .setMessage("ابتدا از بخش پرونده‌های کوپ، تولید اسلب را ثبت کنید؛ سپس فروش را انجام دهید.")
                .setPositiveButton("رفتن به پرونده‌های کوپ"){_,_->blocksPage()}
                .setNegativeButton("بستن",null).show()
            return
        }
        AlertDialog.Builder(this).setTitle("انتخاب گروه اسلب برای فروش")
            .setItems(labels.toTypedArray()){_,which->
                var area=0.0;var qty=0
                db.rows("SELECT area,availableQuantity FROM slabs WHERE id=?",arrayOf(ids[which].toString())){
                    area=it.getDouble(0);qty=it.getInt(1)
                }
                saleForm(ids[which],area,qty)
            }.setNegativeButton("انصراف",null).show()
    }

    private fun slabsPage(blockId:Long) {
        val p=page()
        val produced=db.scalar("SELECT COALESCE(SUM(quantity),0) FROM slabs WHERE blockId=?",arrayOf(blockId.toString()))
        val area=db.decimalScalar("SELECT COALESCE(SUM(area*quantity),0) FROM slabs WHERE blockId=?",arrayOf(blockId.toString()))
        val stock=db.scalar("SELECT COALESCE(SUM(availableQuantity),0) FROM slabs WHERE blockId=? AND status='موجود'",arrayOf(blockId.toString()))
        p.addView(header("اسلب‌های کوپ","تولید: "+produced+" عدد • موجود: "+stock+" عدد • متراژ تولید: "+fmt(area)+" مترمربع"))
        p.addView(statRow(stat("تعداد تولید",produced.toString(),"عدد ثبت‌شده"),stat("متراژ تولید",fmt(area)+" م²","کل تولید کوپ")))
        db.rows("SELECT id,slabCode,area,quantity,availableQuantity,grade,thicknessMm,status,lengthCm,widthCm FROM slabs WHERE blockId=? ORDER BY id DESC",arrayOf(blockId.toString())){
            val id=it.getLong(0);val code=it.getString(1)?: "اسلب";val unit=it.getDouble(2);val producedQty=it.getInt(3);val available=it.getInt(4)
            action(p,code+" • تولید: "+producedQty+" عدد • موجود: "+available+" عدد • "+fmt(unit*producedQty)+" مترمربع",
                (it.getString(5)?: "")+" • "+fmt(it.getDouble(8))+"×"+fmt(it.getDouble(9))+" متر • ضخامت "+fmt(it.getDouble(6))+" متر • "+(it.getString(7)?: "")){slabMenu(id,code,unit,available)}
        }
        p.addView(primary("＋ ثبت گروه اسلب"){slabForm(blockId)})
        setContentView(navigation(p,"کوپ‌ها"))
    }
    private fun reportsPage() {
        val p=page(); p.addView(header("گزارش مدیریتی","نمای مالی و عملکرد تولید"))
        val purchase=db.scalar("SELECT COALESCE(SUM(purchaseCost+transportCost),0) FROM blocks")
        val expense=db.scalar("SELECT COALESCE(SUM(amount),0) FROM expenses")
        val cost=purchase+expense
        val production=db.decimalScalar("SELECT COALESCE(SUM(area*quantity),0) FROM slabs WHERE grade NOT LIKE '%ضایعات%'")
        val sold=db.decimalScalar("SELECT COALESCE(SUM(area),0) FROM sales")
        val revenue=db.scalar("SELECT COALESCE(SUM(total),0) FROM sales")
        val linkedRevenue=db.scalar("SELECT COALESCE(SUM(total),0) FROM sales WHERE blockId IS NOT NULL")
        var costOfGoodsSold=0L
        var linkedSoldArea=0.0
        db.rows("SELECT DISTINCT blockId FROM sales WHERE blockId IS NOT NULL") { saleBlock ->
            val blockId=saleBlock.getLong(0)
            val blockSoldArea=db.decimalScalar("SELECT COALESCE(SUM(area),0) FROM sales WHERE blockId=?",arrayOf(blockId.toString()))
            val goodArea=db.decimalScalar("SELECT COALESCE(SUM(area*quantity),0) FROM slabs WHERE blockId=? AND grade NOT LIKE '%ضایعات%'",arrayOf(blockId.toString()))
            val blockBase=db.scalar("SELECT COALESCE(SUM(purchaseCost+transportCost),0) FROM blocks WHERE id=?",arrayOf(blockId.toString()))
            val blockDirect=db.scalar("SELECT COALESCE(SUM(amount),0) FROM expenses WHERE blockId=? AND isOverhead=0",arrayOf(blockId.toString()))
            val blockCost=blockBase+blockDirect+allocatedOverhead(blockId)
            if(goodArea>0 && blockSoldArea>0) {
                costOfGoodsSold += (blockCost*(blockSoldArea/goodArea)).toLong()
                linkedSoldArea += blockSoldArea
            }
        }
        val unlinkedSoldArea=(sold-linkedSoldArea).coerceAtLeast(0.0)
        val grossProfit=linkedRevenue-costOfGoodsSold
        p.addView(info("خلاصه هزینه و تولید",listOf(
            "تعداد پرونده کوپ" to db.scalar("SELECT COUNT(*) FROM blocks").toString(),
            "خرید و حمل" to money(purchase)+" ریال",
            "هزینه‌های فرآوری و عمومی" to money(expense)+" ریال",
            "کل هزینه ثبت‌شده" to money(cost)+" ریال",
            "متراژ تولید سالم" to fmt(production)+" مترمربع",
            "متراژ فروخته‌شده" to fmt(sold)+" مترمربع",
            "درآمد فروش" to money(revenue)+" ریال",
            "درآمد فروش‌های متصل به کوپ" to money(linkedRevenue)+" ریال",
            "بهای تمام‌شده اسلب‌های فروخته‌شده" to money(costOfGoodsSold)+" ریال",
            "سود ناخالص فروش‌های دارای کوپ" to money(grossProfit)+" ریال"
        )))
        if(unlinkedSoldArea>0.0001) p.addView(note("توجه: برای "+fmt(unlinkedSoldArea)+" مترمربع از فروش‌های قدیمی، کوپ مرتبط ثبت نشده است؛ بنابراین بهای تمام‌شده این مقدار در محاسبه سود ناخالص منظور نشده است."))
        p.addView(section("بهای تمام‌شده به تفکیک کوپ","هزینه خرید، حمل، مستقیم و سهم هزینه عمومی"))
        db.rows("SELECT id,code,purchaseCost,transportCost,weight FROM blocks ORDER BY id DESC") { c ->
            val id=c.getLong(0); val code=c.getString(1)?: ""
            val base=c.getLong(2)+c.getLong(3)
            val direct=db.scalar("SELECT COALESCE(SUM(amount),0) FROM expenses WHERE blockId=? AND isOverhead=0",arrayOf(id.toString()))
            val overheadShare=allocatedOverhead(id)
            val blockArea=db.decimalScalar("SELECT COALESCE(SUM(area*quantity),0) FROM slabs WHERE blockId=? AND grade NOT LIKE '%ضایعات%'",arrayOf(id.toString()))
            val totalBlock=base+direct+overheadShare
            action(p,"کوپ "+code,"هزینه کل: "+money(totalBlock)+" ریال • تولید: "+fmt(blockArea)+" م² • هر متر: "+if(blockArea>0) money((totalBlock/blockArea).toLong())+" ریال" else "تولید ثبت نشده") { blockDetail(id) }
        }
        p.addView(note("هزینه‌های عمومی بر اساس روش تخصیص ثبت‌شده سرشکن می‌شوند: وزن کوپ، متراژ تولید یا سهم مساوی. برای تخصیص متراژی، بهتر است ابتدا متراژ تولید کوپ‌ها ثبت شود."))
        setContentView(navigation(p,"گزارش"))
    }

    private fun allocatedOverhead(blockId:Long):Long {
        var blockWeight=0.0
        var blockArea=0.0
        db.rows("SELECT weight FROM blocks WHERE id=?",arrayOf(blockId.toString())) { blockWeight=it.getDouble(0) }
        blockArea=db.decimalScalar("SELECT COALESCE(SUM(area*quantity),0) FROM slabs WHERE blockId=?",arrayOf(blockId.toString()))
        var share=0L
        db.rows("SELECT amount,allocation FROM expenses WHERE isOverhead=1") { c ->
            val amount=c.getLong(0)
            val method=(c.getString(1) ?: "").trim()
            val ratio=when {
                method.contains("وزن") -> {
                    val total=db.decimalScalar("SELECT COALESCE(SUM(weight),0) FROM blocks")
                    if(total>0) blockWeight/total else 0.0
                }
                method.contains("متراژ") -> {
                    val total=db.decimalScalar("SELECT COALESCE(SUM(area*quantity),0) FROM slabs")
                    if(total>0) blockArea/total else 0.0
                }
                else -> {
                    val total=db.scalar("SELECT COUNT(*) FROM blocks")
                    if(total>0) 1.0/total.toDouble() else 0.0
                }
            }
            share += (amount*ratio).toLong()
        }
        return share
    }

    private fun backupMenu() {
        AlertDialog.Builder(this).setTitle("پشتیبان‌گیری اطلاعات")
            .setItems(arrayOf("ذخیره فایل پشتیبان","بازیابی از فایل پشتیبان")) { _, which ->
                if(which==0) {
                    val intent=android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT).apply {
                        addCategory(android.content.Intent.CATEGORY_OPENABLE)
                        type="application/octet-stream"
                        putExtra(android.content.Intent.EXTRA_TITLE,"SANG-backup.db")
                    }
                    startActivityForResult(intent,7101)
                } else {
                    val intent=android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(android.content.Intent.CATEGORY_OPENABLE)
                        type="*/*"
                    }
                    startActivityForResult(intent,7102)
                }
            }.setNegativeButton("انصراف",null).show()
    }

    override fun onActivityResult(requestCode:Int,resultCode:Int,data:android.content.Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if(resultCode!=RESULT_OK || data?.data==null) return
        try {
            val uri=data.data!!
            if(requestCode==7101) {
                val source=getDatabasePath("sang.db")
                contentResolver.openOutputStream(uri)?.use { output ->
                    source.inputStream().use { input -> input.copyTo(output) }
                } ?: throw IllegalStateException("امکان نوشتن فایل پشتیبان وجود ندارد")
                toast("فایل پشتیبان ذخیره شد")
            } else if(requestCode==7102) {
                val temp=java.io.File(cacheDir,"sang-restore.db")
                contentResolver.openInputStream(uri)?.use { input ->
                    temp.outputStream().use { output -> input.copyTo(output) }
                } ?: throw IllegalStateException("فایل انتخاب‌شده قابل خواندن نیست")
                db.close()
                val target=getDatabasePath("sang.db")
                target.parentFile?.mkdirs()
                temp.copyTo(target,true)
                db=SangDatabase(this)
                toast("بازیابی انجام شد")
                dashboard()
            }
        } catch(e:Exception) {
            toast("خطا در پشتیبان‌گیری یا بازیابی: "+(e.message ?: "نامشخص"))
        }
    }

    private fun blockForm() {
        val f=fields(listOf("کد کوپ (الزامی)","نوع سنگ","نام معدن","فروشنده","تاریخ خرید شمسی (۱۴۰۵/۰۹/۱۲)","وزن (تن)","طول (متر)","عرض (متر)","ارتفاع (متر)","قیمت خرید (ریال)","هزینه حمل (ریال)","توضیحات"))
        formDialog("ایجاد پرونده کوپ",f) {
            val code=f[0].text.toString().trim()
            if(code.isBlank()) { toast("کد کوپ الزامی است"); validationFailed=true; return@formDialog }
            val v=ContentValues().apply {
                put("code",code); put("stoneType",f[1].text.toString()); put("quarry",f[2].text.toString()); put("supplier",f[3].text.toString())
                put("purchaseDate",f[4].text.toString()); put("weight",number(f[5].text.toString()))
                put("length",number(f[6].text.toString())); put("width",number(f[7].text.toString())); put("height",number(f[8].text.toString()))
                put("purchaseCost",longNum(f[9].text.toString())); put("transportCost",longNum(f[10].text.toString())); put("notes",f[11].text.toString())
            }
            val id=db.insert("blocks",v)
            if(id>0) { toast("پرونده کوپ ثبت شد"); blockDetail(id) } else toast("کد کوپ تکراری است یا ثبت انجام نشد")
        }
    }

    private fun expenseForm(blockId:Long?,overhead:Boolean) {
        val f=fields(listOf("عنوان هزینه (انتخاب از فهرست)","نرخ یا مبلغ (ریال)","مقدار محاسبه‌شده","واحد","تاریخ شمسی (۱۴۰۵/۰۹/۱۲)","روش تخصیص هزینه عمومی","توضیحات"))
        f[2].visibility=View.GONE; f[3].visibility=View.GONE
        if(overhead) f[5].hint="سهم مساوی / بر اساس وزن / بر اساس متراژ" else f[5].visibility=View.GONE
        val expenseNames=mutableListOf<String>()
        db.rows("SELECT name FROM stages WHERE active=1 ORDER BY sortOrder,id"){expenseNames.add(it.getString(0)?: "")}
        var selectedExpenseTitle=""
        lateinit var basis:Spinner
        val parent=f[1].parent as? ViewGroup
        val options=if(overhead) listOf("مبلغ توافقی کل کارخانه") else listOf("مبلغ توافقی برای کل کوپ","نرخ بر اساس مترمربع اسلب","نرخ بر اساس وزن کوپ (تن)")
        basis=Spinner(this).apply { adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,options) }
        if(parent!=null) parent.addView(basis,parent.indexOfChild(f[1]))
        val preview=TextView(this).apply{textSize=13f;setTextColor(teal);gravity=Gravity.RIGHT;setPadding(dp(8),dp(8),dp(8),dp(12))}
        if(parent!=null) parent.addView(preview,parent.indexOfChild(f[1])+1)
        var blockWeight=0.0; var blockArea=0.0
        if(blockId!=null) {
            db.rows("SELECT weight FROM blocks WHERE id=?",arrayOf(blockId.toString())){blockWeight=it.getDouble(0)}
            blockArea=db.decimalScalar("SELECT COALESCE(SUM(area*quantity),0) FROM slabs WHERE blockId=?",arrayOf(blockId.toString()))
        }
        fun refreshPreview() {
            val rate=longNum(f[1].text.toString())
            if(overhead) { f[1].hint="مبلغ کل هزینه کارخانه (ریال)"; preview.text="هزینه عمومی کارخانه؛ مبلغ طبق روش تخصیص سرشکن می‌شود." }
            else when(basis.selectedItemPosition) {
                1 -> { f[1].hint="نرخ هر مترمربع (ریال)"; preview.text="متراژ اسلب ثبت‌شده: "+fmt(blockArea)+" م²\nمبلغ نهایی: "+money((rate*blockArea).toLong())+" ریال" }
                2 -> { f[1].hint="نرخ هر تن وزن کوپ (ریال)"; preview.text="وزن کوپ: "+fmt(blockWeight)+" تن\nمبلغ نهایی: "+money((rate*blockWeight).toLong())+" ریال" }
                else -> { f[1].hint="مبلغ توافقی کل کوپ (ریال)"; preview.text="مبلغ نهایی توافق‌شده: "+money(rate)+" ریال" }
            }
        }
        f[0].isFocusable=false
        f[0].isClickable=true
        f[0].setOnClickListener {
            if(expenseNames.isEmpty()) toast("ابتدا از بخش عنوان هزینه‌ها، عنوان جدید تعریف کنید.")
            else AlertDialog.Builder(this).setTitle("انتخاب عنوان هزینه")
                .setItems(expenseNames.toTypedArray()){_,index->
                    val chosen=expenseNames[index];selectedExpenseTitle=chosen;f[0].setText(chosen)
                    db.rows("SELECT defaultRate FROM stages WHERE name=? AND active=1 LIMIT 1",arrayOf(chosen)){c->if(f[1].text.isBlank())f[1].setText(c.getLong(0).toString())}
                    if(chosen.contains("کود")&&!overhead) basis.setSelection(2)
                    refreshPreview()
                }.show()
        }
        basis.onItemSelectedListener=object:android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent:android.widget.AdapterView<*>?) {}
            override fun onItemSelected(parent:android.widget.AdapterView<*>?,view:View?,position:Int,id:Long) { refreshPreview() }
        }
        f[1].addTextChangedListener(object:TextWatcher {
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) { refreshPreview() }
            override fun afterTextChanged(s:Editable?) {}
        })
        refreshPreview()
        formDialog(if(overhead) "ثبت هزینه عمومی کارخانه" else "ثبت هزینه کوپ",f) {
            val chosenTitle=selectedExpenseTitle.ifBlank { f[0].text.toString().trim() }
            if(chosenTitle.isBlank() || !expenseNames.contains(chosenTitle)) {toast("عنوان هزینه را از فهرست انتخاب کنید؛ برای افزودن عنوان، وارد بخش عنوان هزینه‌ها شوید.");validationFailed=true;return@formDialog}
            val rate=longNum(f[1].text.toString())
            if(rate<=0) {toast("مبلغ یا نرخ را وارد کنید");validationFailed=true;return@formDialog}
            val selection=if(overhead)0 else basis.selectedItemPosition
            val quantity=when(selection){1->blockArea;2->blockWeight;else->1.0}
            if(!overhead&&selection==1&&quantity<=0){toast("برای محاسبه متری، ابتدا اسلب‌های این کوپ را ثبت کنید");validationFailed=true;return@formDialog}
            if(!overhead&&selection==2&&quantity<=0){toast("وزن کوپ ثبت نشده است؛ ابتدا وزن کوپ را اصلاح کنید");validationFailed=true;return@formDialog}
            val total=if(selection==0)rate else(rate*quantity).toLong()
            val unit=when(selection){1->"مترمربع";2->"تن";else->"کل کوپ"}
            val v=ContentValues().apply {
                if(blockId!=null)put("blockId",blockId)
                put("title",chosenTitle);put("category","")
                put("amount",total);put("quantity",quantity);put("unit",unit);put("expenseDate",f[4].text.toString())
                put("isOverhead",if(overhead)1 else 0);put("allocation",if(overhead)f[5].text.toString() else "")
                put("notes",f[6].text.toString())
            }
            db.insert("expenses",v);toast("هزینه «"+chosenTitle+"» ثبت شد: "+money(total)+" ریال")
            if(blockId!=null)blockDetail(blockId)else dashboard()
        }
    }

    private fun slabForm(blockId:Long,returnToSales:Boolean=false) {
        val f=fields(listOf("کد / نام گروه اسلب (اختیاری)","طول هر اسلب (متر)","عرض هر اسلب (متر)","ضخامت (متر)","درجه کیفیت","تعداد اسلب تولیدشده","توضیحات"))
        val oldArea=db.decimalScalar("SELECT COALESCE(SUM(area*quantity),0) FROM slabs WHERE blockId=?",arrayOf(blockId.toString()))
        val oldCount=db.scalar("SELECT COALESCE(SUM(quantity),0) FROM slabs WHERE blockId=?",arrayOf(blockId.toString()))
        val preview=TextView(this).apply{textSize=14f;setTextColor(teal);gravity=Gravity.RIGHT;setPadding(dp(10),dp(8),dp(10),dp(12))}
        val box=f[0].parent as? ViewGroup
        if(box!=null)box.addView(preview,box.indexOfChild(f[1]))
        f[5].setText("1")
        fun updatePreview(){
            val unit=number(f[1].text.toString())*number(f[2].text.toString())
            val qty=number(f[5].text.toString()).toInt().coerceAtLeast(0)
            preview.text="متراژ یک اسلب: "+fmt(unit)+" مترمربع\nتعداد این گروه: "+qty+" عدد\nمتراژ کل گروه: "+fmt(unit*qty)+" مترمربع\nتولید قبلی کوپ: "+oldCount+" عدد • "+fmt(oldArea)+" مترمربع\nپس از ثبت: "+(oldCount+qty)+" عدد • "+fmt(oldArea+unit*qty)+" مترمربع"
        }
        val watcher=object:TextWatcher{override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){};override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){updatePreview()};override fun afterTextChanged(s:Editable?){}}
        f[1].addTextChangedListener(watcher);f[2].addTextChangedListener(watcher);f[5].addTextChangedListener(watcher);updatePreview()
        formDialog("ثبت گروه اسلب تولیدشده",f){
            val l=number(f[1].text.toString());val w=number(f[2].text.toString());val qty=number(f[5].text.toString()).toInt()
            if(l<=0||w<=0){toast("طول و عرض هر اسلب را وارد کنید");validationFailed=true;return@formDialog}
            if(qty<=0){toast("تعداد اسلب باید حداقل یک عدد باشد");validationFailed=true;return@formDialog}
            val unit=l*w
            val code=f[0].text.toString().trim().ifBlank{"SL-"+blockId+"-"+java.lang.System.currentTimeMillis()}
            val v=ContentValues().apply{put("blockId",blockId);put("slabCode",code);put("lengthCm",l);put("widthCm",w);put("thicknessMm",number(f[3].text.toString()));put("area",unit);put("quantity",qty);put("availableQuantity",qty);put("grade",f[4].text.toString().ifBlank{"درجه یک"});put("notes",f[6].text.toString())}
            db.insert("slabs",v)
            val totalCount=db.scalar("SELECT COALESCE(SUM(quantity),0) FROM slabs WHERE blockId=?",arrayOf(blockId.toString()))
            val totalArea=db.decimalScalar("SELECT COALESCE(SUM(area*quantity),0) FROM slabs WHERE blockId=?",arrayOf(blockId.toString()))
            toast("گروه ثبت شد؛ تعداد کل: "+totalCount+" • متراژ کل: "+fmt(totalArea)+" مترمربع");if(returnToSales)salesPage()else blockDetail(blockId)
        }
    }
    private fun stageForm() {
        val f=fields(listOf("عنوان هزینه","واحد پیش‌فرض (توضیحی)","نرخ پیشنهادی (ریال)","ترتیب نمایش"))
        formDialog("افزودن عنوان هزینه",f) {
            if(f[0].text.isBlank()) { toast("عنوان هزینه را وارد کنید"); validationFailed=true; return@formDialog }
            val v=ContentValues().apply { put("name",f[0].text.toString()); put("unit",f[1].text.toString().ifBlank{"مبلغ ثابت"}); put("defaultRate",longNum(f[2].text.toString())); put("sortOrder",number(f[3].text.toString()).toInt()) }
            db.insert("stages",v); stagesPage()
        }
    }

    private fun statusDialog(id:Long,current:String) {
        val choices=arrayOf("خریداری‌شده","در حال فرآوری","تکمیل‌شده","بسته‌شده")
        AlertDialog.Builder(this).setTitle("وضعیت پرونده").setSingleChoiceItems(choices,choices.indexOf(current).coerceAtLeast(0)){d,n->
            db.update("blocks",ContentValues().apply{put("status",choices[n])},"id=?",arrayOf(id.toString())); d.dismiss(); blockDetail(id)
        }.setNegativeButton("انصراف",null).show()
    }

    private fun slabMenu(id:Long,code:String,unitArea:Double,quantity:Int) {
        if(quantity<=0){AlertDialog.Builder(this).setTitle(code).setMessage("این گروه موجودی قابل فروش ندارد.").setPositiveButton("بستن",null).show();return}
        AlertDialog.Builder(this).setTitle(code).setMessage("تعداد موجود: "+quantity+" عدد\nمتراژ هر اسلب: "+fmt(unitArea)+" مترمربع\nمتراژ موجود گروه: "+fmt(unitArea*quantity)+" مترمربع")
            .setItems(arrayOf("ثبت فروش تعدادی","خارج کردن کل موجودی گروه از انبار / ضایعات")){_,which->
                if(which==0)saleForm(id,unitArea,quantity) else {db.update("slabs",ContentValues().apply{put("status","خارج‌شده");put("grade","ضایعات");put("availableQuantity",0)},"id=?",arrayOf(id.toString()));inventoryPage()}
            }.setNegativeButton("بستن",null).show()
    }
    private fun saleForm(slabId:Long,unitArea:Double,availableCount:Int) {
        var blockId=0L
        db.rows("SELECT blockId FROM slabs WHERE id=?",arrayOf(slabId.toString())){blockId=it.getLong(0)}
        val f=fields(listOf("تعداد اسلب فروخته‌شده","قیمت هر مترمربع (ریال)","نام مشتری","تاریخ فروش شمسی (۱۴۰۵/۰۹/۱۲)","توضیحات"))
        f[0].setText(availableCount.toString())
        formDialog("ثبت فروش اسلب",f){
            val qty=number(f[0].text.toString()).toInt();val price=longNum(f[1].text.toString())
            if(qty<=0||qty>availableCount){toast("تعداد فروش باید بین ۱ تا "+availableCount+" باشد");validationFailed=true;return@formDialog}
            val soldArea=unitArea*qty;val total=(soldArea*price).toLong()
            val v=ContentValues().apply{put("slabId",slabId);put("blockId",blockId);put("saleDate",f[3].text.toString());put("area",soldArea);put("quantity",qty);put("unitPrice",price);put("total",total);put("customer",f[2].text.toString());put("notes",f[4].text.toString())}
            db.insert("sales",v)
            val remain=availableCount-qty
            val changes=ContentValues().apply{put("availableQuantity",remain);if(remain==0)put("status","فروخته‌شده")}
            db.update("slabs",changes,"id=?",arrayOf(slabId.toString()))
            toast("فروش "+qty+" اسلب ("+fmt(soldArea)+" مترمربع) ثبت شد: "+money(total)+" ریال");salesPage()
        }
    }
    private fun fields(names:List<String>):List<EditText> {
        val box=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(18),dp(8),dp(18),dp(8));layoutDirection=View.LAYOUT_DIRECTION_RTL}
        val result=names.map { name ->
            val e=EditText(this).apply {
                hint=name; textSize=14f; setTextColor(ink); setHintTextColor(muted); gravity=Gravity.RIGHT
                setSingleLine(true); layoutDirection=View.LAYOUT_DIRECTION_RTL; setPadding(dp(12),dp(8),dp(12),dp(8))
                background=android.graphics.drawable.GradientDrawable().apply{setColor(Color.rgb(246,248,250));cornerRadius=dp(10).toFloat();setStroke(dp(1),Color.rgb(224,231,236))}
            }
            if(name.contains("تاریخ")) {
                e.inputType=android.text.InputType.TYPE_CLASS_TEXT
                e.setOnClickListener { showJalaliDatePicker(e) }
                e.setOnFocusChangeListener { _,focused -> if(focused && e.text.isNullOrBlank()) showJalaliDatePicker(e) }
                e.addTextChangedListener(object:TextWatcher {
                    private var editing=false
                    override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
                    override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) {}
                    override fun afterTextChanged(value:Editable?) {
                        if(editing) return
                        val digits=value.toString().digits().filter{it.isDigit()}.take(8)
                        val formatted=when { digits.length<=4 -> digits; digits.length<=6 -> digits.substring(0,4)+"/"+digits.substring(4); else -> digits.substring(0,4)+"/"+digits.substring(4,6)+"/"+digits.substring(6) }
                        if(formatted!=value.toString()) { editing=true; e.setText(formatted); e.setSelection(formatted.length); editing=false }
                    }
                })
            } else if(name.contains("(متر)") || name.contains("وزن (تن)") || name.contains("متراژ") || name.contains("مقدار") || name.contains("تعداد")) {
                e.inputType=android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            } else if(name.contains("ریال") || name.contains("مبلغ") || name.contains("قیمت") || (name.contains("هزینه") && !name.contains("عنوان")) || name.contains("نرخ")) {
                e.inputType=android.text.InputType.TYPE_CLASS_NUMBER
                e.addTextChangedListener(object:TextWatcher {
                    private var editing=false
                    override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
                    override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) {}
                    override fun afterTextChanged(value:Editable?) {
                        if(editing) return
                        val raw=value.toString().digits().filter{it.isDigit()}
                        val formatted=raw.toLongOrNull()?.let{money(it)} ?: raw
                        if(formatted!=value.toString()) {
                            val digitsBefore=value.toString().take(e.selectionStart.coerceAtLeast(0)).count{it.isDigit()}
                            editing=true; e.setText(formatted)
                            var cursor=0; var seen=0
                            while(cursor<formatted.length && seen<digitsBefore) { if(formatted[cursor].isDigit()) seen++; cursor++ }
                            e.setSelection(cursor.coerceIn(0,formatted.length)); editing=false
                        }
                    }
                })
            }
            box.addView(e,LinearLayout.LayoutParams(-1,dp(50)).apply{bottomMargin=dp(7)})
            e
        }
        containers[result.hashCode()]=box
        return result
    }

    private fun formDialog(title:String,fields:List<EditText>,save:()->Unit) {
        val box=containers.remove(fields.hashCode())?:LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}.also{b->fields.forEach{b.addView(it)}}
        val scroll=ScrollView(this).apply{addView(box)}
        val d=AlertDialog.Builder(this).setTitle(title).setView(scroll).setPositiveButton("ذخیره",null).setNegativeButton("انصراف",null).create()
        d.setOnShowListener { d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { validationFailed=false; save(); if(!validationFailed) d.dismiss() } }
        d.show()
    }

    private fun showJalaliDatePicker(target:EditText) {
        val now=gregorianToJalali(java.util.Calendar.getInstance())
        val parts=target.text.toString().split("/")
        val y=parts.getOrNull(0)?.toIntOrNull() ?: now[0]
        val m=parts.getOrNull(1)?.toIntOrNull() ?: now[1]
        val d=parts.getOrNull(2)?.toIntOrNull() ?: now[2]
        val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER;layoutDirection=View.LAYOUT_DIRECTION_LTR;setPadding(dp(12),dp(12),dp(12),dp(12))}
        val year=NumberPicker(this).apply{minValue=1300;maxValue=1500;value=y.coerceIn(1300,1500);wrapSelectorWheel=false}
        val month=NumberPicker(this).apply{minValue=1;maxValue=12;value=m.coerceIn(1,12);wrapSelectorWheel=false}
        val day=NumberPicker(this).apply{minValue=1;maxValue=jalaliMonthDays(year.value,month.value);value=d.coerceIn(1,maxValue);wrapSelectorWheel=false}
        month.setOnValueChangedListener{_,_,v->day.maxValue=jalaliMonthDays(year.value,v);if(day.value>day.maxValue)day.value=day.maxValue}
        year.setOnValueChangedListener{_,_,v->day.maxValue=jalaliMonthDays(v,month.value);if(day.value>day.maxValue)day.value=day.maxValue}
        row.addView(year,LinearLayout.LayoutParams(0,dp(145),1f));row.addView(month,LinearLayout.LayoutParams(0,dp(145),1f));row.addView(day,LinearLayout.LayoutParams(0,dp(145),1f))
        AlertDialog.Builder(this).setTitle("انتخاب تاریخ شمسی").setView(row)
            .setPositiveButton("تأیید"){_,_->target.setText("%04d/%02d/%02d".format(Locale.US,year.value,month.value,day.value))}
            .setNegativeButton("انصراف",null).show()
    }
    private fun jalaliMonthDays(year:Int,month:Int)=when{month in 1..6->31;month in 7..11->30;isJalaliLeap(year)->30;else->29}
    private fun isJalaliLeap(year:Int):Boolean {
        val breaks=intArrayOf(-61,9,38,199,426,686,756,818,1111,1181,1210,1635,2060,2097,2192,2262,2324,2394,2456,3178)
        if(year<breaks.first()||year>=breaks.last())return false
        var jp=breaks[0];var jump=0
        for(i in 1 until breaks.size){val jm=breaks[i];jump=jm-jp;if(year<jm)break;jp=jm}
        var n=year-jp
        if(jump-n<6)n=n-jump+((jump+4)/33)*33
        var leap=((n+1)%33-1)%4
        if(leap==-1)leap=4
        return leap==0
    }
    private fun gregorianToJalali(cal:java.util.Calendar):IntArray {
        val gy=cal.get(java.util.Calendar.YEAR);val gm=cal.get(java.util.Calendar.MONTH)+1;val gd=cal.get(java.util.Calendar.DAY_OF_MONTH)
        val gdm=intArrayOf(0,31,if(java.util.GregorianCalendar().isLeapYear(gy))29 else 28,31,30,31,30,31,31,30,31,30,31)
        var days=355666+365*gy+(gy+3)/4-(gy+99)/100+(gy+399)/400+gd
        for(i in 0 until gm-1)days+=gdm[i+1]
        var jy=-1595+33*(days/12053);days%=12053;jy+=4*(days/1461);days%=1461
        if(days>365){jy+=(days-1)/365;days=(days-1)%365}
        val jm=if(days<186)1+days/31 else 7+(days-186)/30
        val jd=1+(if(days<186)days%31 else (days-186)%30)
        return intArrayOf(jy,jm,jd)
    }

    private fun page()=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(bg);layoutDirection=View.LAYOUT_DIRECTION_RTL;setPadding(dp(16),dp(14),dp(16),dp(18))}
    private fun header(t:String,s:String):View {
        val v=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(18),dp(20),dp(18),dp(20));background=android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.RIGHT_LEFT,intArrayOf(Color.rgb(31,59,79),navy)).apply{cornerRadius=dp(18).toFloat()}}
        v.addView(label(t,22,white,true)); v.addView(label(s,12,0xFFD4E0E7.toInt(),false).apply{setPadding(0,dp(7),0,0)})
        return top(v,4)
    }
    private fun section(t:String,s:String):View {
        val v=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(0,dp(19),0,dp(8))}
        v.addView(label(t,17,ink,true));v.addView(label(s,11,muted,false).apply{setPadding(0,dp(4),0,0)})
        return v
    }
    private fun stat(t:String,v:String,s:String):View {
        val c=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(13),dp(13),dp(13),dp(13));background=rounded(white,14)}
        c.addView(label(t,11,muted,false));c.addView(label(v,18,teal,true).apply{setPadding(0,dp(7),0,dp(3))});c.addView(label(s,10,muted,false))
        return top(c,8)
    }
    private fun statRow(a:View,b:View)=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;weightSum=2f;addView(a,weight());addView(b,weight())}.also{it.layoutParams=LinearLayout.LayoutParams(-1,-2)}
    private fun action(p:LinearLayout,t:String,s:String,fn:()->Unit) {
        val c=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(15),dp(14),dp(15),dp(14));background=rounded(white,14);isClickable=true;isFocusable=true;setOnClickListener{fn()}}
        c.addView(label(t,15,navy,true));c.addView(label(s,11,muted,false).apply{setPadding(0,dp(5),0,0)})
        p.addView(top(c,9))
    }
    private fun info(t:String,items:List<Pair<String,String>>):View {
        val c=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(15),dp(14),dp(15),dp(14));background=rounded(white,14)}
        c.addView(label(t,15,navy,true))
        items.forEach{pair->
            val r=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(0,dp(8),0,dp(2))}
            r.addView(label(pair.first,12,muted,false),LinearLayout.LayoutParams(0,-2,1f));r.addView(label(pair.second,12,ink,true));c.addView(r)
        }
        return top(c,10)
    }
    private fun note(t:String)=label(t,11,muted,false).apply{setPadding(dp(13),dp(13),dp(13),dp(13));background=rounded(Color.rgb(231,240,243),12);layoutParams=LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(15)}}
    private fun empty(t:String,s:String):View {
        val c=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER;setPadding(dp(18),dp(25),dp(18),dp(25));background=rounded(white,14)}
        c.addView(label("◇",28,teal,true));c.addView(label(t,15,ink,true).apply{setPadding(0,dp(7),0,0)});c.addView(label(s,11,muted,false).apply{setPadding(0,dp(5),0,0)})
        return top(c,14)
    }
    private fun primary(t:String,fn:()->Unit)=Button(this).apply{text=t;isAllCaps=false;textSize=14f;setTextColor(white);backgroundTintList=android.content.res.ColorStateList.valueOf(teal);setOnClickListener{fn()};layoutParams=LinearLayout.LayoutParams(-1,dp(50)).apply{topMargin=dp(12)}}
    private fun navigation(content:LinearLayout,selected:String):View {
        val root=findViewById<ViewGroup>(android.R.id.content)
        if(clearHistoryOnNextNavigation) {
            clearHistoryOnNextNavigation=false
            screenHistory.clear()
        } else if(root.childCount>0) {
            val previous=root.getChildAt(0)
            root.removeView(previous)
            screenHistory.addLast(previous)
            while(screenHistory.size>30)screenHistory.removeFirst()
        }
        val outer=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(bg)}
        val topBar=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(16),dp(10),dp(16),dp(10));setBackgroundColor(white);elevation=dp(3).toFloat()}
        topBar.addView(label(selected,14,navy,true),LinearLayout.LayoutParams(0,-2,1f))
        outer.addView(topBar)
        outer.addView(ScrollView(this).apply{isFillViewport=false;addView(content)},LinearLayout.LayoutParams(-1,0,1f))
        val bar=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER;setBackgroundColor(white);elevation=dp(8).toFloat()}
        listOf("خانه","کوپ‌ها","مراحل","انبار","فروش","گزارش").forEach{item->
            val v=TextView(this).apply{text=item;gravity=Gravity.CENTER;textSize=10f;setTextColor(if(item==selected)teal else muted);setPadding(dp(2),dp(13),dp(2),dp(13));setOnClickListener{screenHistory.clear();clearHistoryOnNextNavigation=true;when(item){"خانه"->dashboard();"کوپ‌ها"->blocksPage();"مراحل"->stagesPage();"انبار"->inventoryPage();"فروش"->salesPage();"گزارش"->reportsPage()}}}
            bar.addView(v,LinearLayout.LayoutParams(0,-2,1f))
        }
        outer.addView(bar)
        val backArea=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            gravity=Gravity.CENTER
            setPadding(dp(14),dp(7),dp(14),dp(12))
            setBackgroundColor(white)
            elevation=dp(5).toFloat()
        }
        val back=Button(this).apply {
            text="‹  بازگشت به صفحه قبل"
            isAllCaps=false
            textSize=14f
            setTextColor(teal)
            backgroundTintList=android.content.res.ColorStateList.valueOf(Color.rgb(232,244,241))
            setOnClickListener { handleBackPress() }
        }
        backArea.addView(back,LinearLayout.LayoutParams(-1,dp(46)))
        outer.addView(backArea)
        return outer
    }
    private fun label(t:String,size:Int,color:Int,bold:Boolean)=TextView(this).apply{text=t;textSize=size.toFloat();setTextColor(color);gravity=Gravity.RIGHT or Gravity.CENTER_VERTICAL;typeface=if(bold)Typeface.create("sans-serif",Typeface.BOLD) else Typeface.create("sans-serif",Typeface.NORMAL);textDirection=View.TEXT_DIRECTION_RTL}
    private fun rounded(color:Int,r:Int)=android.graphics.drawable.GradientDrawable().apply{setColor(color);cornerRadius=dp(r).toFloat();setStroke(dp(1),if(color==white)Color.rgb(230,235,239) else color)}
    private fun top(v:View,n:Int):View{v.layoutParams=LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(n)};return v}
    private fun weight()=LinearLayout.LayoutParams(0,-2,1f).apply{marginStart=dp(4);marginEnd=dp(4)}
    private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
    private fun number(s:String):Double=s.trim().replace(",","").replace("٬","").replace("٫",".").digits().toDoubleOrNull()?:0.0
    private fun longNum(s:String)=number(s).toLong()
    private fun String.digits()=map{c->when(c){in '۰'..'۹'->'0'+(c-'۰');in '٠'..'٩'->'0'+(c-'٠');else->c}}.joinToString("")
    private fun fmt(n:Double)=DecimalFormat("#,##0.##",DecimalFormatSymbols(Locale.US)).format(n)
    private fun money(n:Long)=DecimalFormat("#,##0",DecimalFormatSymbols(Locale.US)).format(n)
    private fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_SHORT).show()
}
